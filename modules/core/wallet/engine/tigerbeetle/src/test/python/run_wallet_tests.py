"""Run the wallet engine suite on disposable loopback-only databases."""
from contextlib import ExitStack, contextmanager
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import tempfile
import time

MODULES = Path(__file__).resolve().parents[7]


def binary(name):
    path = os.getenv(name.upper()) or shutil.which(name) or Path.home() / "Tools" / name / name
    if not os.access(path, os.X_OK):
        raise SystemExit(f"Set {name.upper()} to the {name} executable")
    return str(Path(path).resolve())


def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


@contextmanager
def server(args, log, ready):
    with log.open("w") as output:
        process = subprocess.Popen(args, stdout=output, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 40
            while process.poll() is None and time.monotonic() < deadline:
                if ready(log.read_text()):
                    yield
                    return
                time.sleep(0.1)
            raise RuntimeError(log.read_text()[-3000:])
        finally:
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()


def run():
    mysql = binary("mysqld")
    tb = binary("tigerbeetle")
    nats = os.getenv("NATS_SERVER") or shutil.which("nats-server")
    if not nats:
        nats = next((str(p) for p in (Path.home() / "Tools").glob("nats-server*/nats-server")
                     if os.access(p, os.X_OK)), None)
    if not nats:
        raise SystemExit("Set NATS_SERVER to the nats-server executable")
    rounds = int(os.getenv("WALLET_TEST_ROUNDS", "100"))
    if rounds < 1:
        raise SystemExit("WALLET_TEST_ROUNDS must be positive")

    with tempfile.TemporaryDirectory(prefix="wallet-") as directory, ExitStack() as servers:
        root = Path(directory)
        password = secrets.token_hex(24)
        port = free_port()
        commands = root / "init.sql"
        commands.write_text(
            f"ALTER USER 'root'@'localhost' IDENTIFIED BY '{password}';\n"
            "CREATE DATABASE wallet_history_test;\n"
            "CREATE DATABASE wallet_history_engine_test;\n"
            "CREATE DATABASE wallet_nats_mysql;\n"
            "CREATE DATABASE wallet_nats_tiger;\n"
            "CREATE DATABASE wallet_nats_engine;\n"
            "CREATE DATABASE wallet_cutoff_test;\n"
            "CREATE DATABASE wallet_test;\n"
        )
        args = [mysql, "--no-defaults", f"--basedir={Path(mysql).parent.parent}",
                f"--datadir={root}/data"]
        subprocess.run(args + ["--initialize-insecure"], check=True, timeout=60)
        servers.enter_context(server(
            args + ["--mysqlx=OFF", "--bind-address=127.0.0.1", f"--port={port}",
                    f"--socket={root}/db.sock", f"--pid-file={root}/db.pid",
                    f"--init-file={commands}"],
            root / "mysql.log", lambda log: "ready for connections" in log))

        replica = root / "wallet.tigerbeetle"
        subprocess.run([tb, "format", "--cluster=0", "--replica=0", "--replica-count=1",
                        replica], check=True, timeout=60)
        address = f"127.0.0.1:{free_port()}"
        servers.enter_context(server(
            [tb, "start", f"--addresses={address}", "--cache-grid=64MiB", replica],
            root / "tb.log", lambda log: "listening" in log))

        nats_port = free_port()
        servers.enter_context(server(
            [nats, "-a", "127.0.0.1", "-p", str(nats_port)], root / "nats.log",
            lambda log: "Server is ready" in log))

        env = dict(os.environ, WALLET_NATS_URL=f"nats://127.0.0.1:{nats_port}",
                   WALLET_HISTORY_TEST_PORT=str(port),
                   WALLET_TEST_MYSQL_PORT=str(port), WALLET_TEST_MYSQL_PASSWORD=password)
        subprocess.run([binary("mvn"), "-f", MODULES / "pom.xml", "-pl",
                        ":mojave-core-wallet-intercom-replier", "-am", "test",
                        "-Dtest=WalletNatsTest,WalletHistoryTest,TigerBeetlePhase*Test,TigerBeetleWalletModelTest,WalletEngineParityTest",
                        "-Dsurefire.failIfNoSpecifiedTests=false",
                        f"-Dtigerbeetle.emptyReplica={address}", f"-Dwallet.test.rounds={rounds}"],
                       env=env, check=True, timeout=max(240, rounds * 2))


if __name__ == "__main__":
    run()
