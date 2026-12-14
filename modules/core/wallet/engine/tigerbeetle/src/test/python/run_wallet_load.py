"""Benchmark reserve + commit on an isolated TigerBeetle replica."""
import argparse
from pathlib import Path
import subprocess
import tempfile

from run_wallet_tests import MODULES, binary, free_port, server


def run():
    parser = argparse.ArgumentParser(description=__doc__)
    count = parser.add_mutually_exclusive_group()
    count.add_argument("--total", type=int, help="measured transfers across all workers")
    count.add_argument("--rounds", type=int, default=1000, help="measured transfers per worker")
    parser.add_argument("--parallel", type=int, default=1, help="workers per route (three routes)")
    parser.add_argument("--warmup", type=int, default=100, help="unmeasured transfers per worker")
    args = parser.parse_args()
    if args.rounds < 1 or args.parallel < 1 or args.warmup < 0:
        parser.error("rounds and parallel must be positive and warmup must be nonnegative")

    if args.total is not None and args.total < 3 * args.parallel:
        parser.error("total must allow at least one transfer per worker")

    tb = binary("tigerbeetle")
    with tempfile.TemporaryDirectory(prefix="wallet-load-") as directory:
        root = Path(directory)
        replica = root / "wallet.tigerbeetle"
        subprocess.run([tb, "format", "--cluster=0", "--replica=0", "--replica-count=1",
                        replica], check=True, timeout=60)
        address = f"127.0.0.1:{free_port()}"
        with server([tb, "start", f"--addresses={address}", "--cache-grid=64MiB", replica],
                    root / "tb.log", lambda log: "listening" in log):
            subprocess.run([binary("mvn"), "-f", MODULES / "pom.xml", "-pl",
                            ":mojave-core-wallet-engine-tigerbeetle", "-am", "test",
                            "-Dtest=TigerBeetleWalletOperationEngineLT",
                            "-Dsurefire.failIfNoSpecifiedTests=false",
                            f"-Dtigerbeetle.emptyReplica={address}",
                            f"-Dwallet.load.total={args.total or args.rounds * args.parallel * 3}",
                            f"-Dwallet.load.parallel={args.parallel}",
                            f"-Dwallet.load.warmup={args.warmup}"], check=True)


if __name__ == "__main__":
    run()
