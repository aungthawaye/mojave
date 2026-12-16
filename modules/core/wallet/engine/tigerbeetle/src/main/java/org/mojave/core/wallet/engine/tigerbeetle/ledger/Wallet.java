package org.mojave.core.wallet.engine.tigerbeetle.ledger;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.DuplicateWalletIdException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.Account;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.AccountCode;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.AccountFunction;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.AccountFunction.AccountReceipt;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.AccountFunction.BalanceReceipt;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.CashFunction;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.CashFunction.CashReceipt;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.LiquidityFunction;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.LiquidityFunction.LiquidityReceipt;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.LiquidityFunction.ReservationReceipt;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.PositionFunction;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.transfer.TransferIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.UserData;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;

/** A ledger-bound wallet. Balances are always read from the engine. */
public final class Wallet {

    private final Ledger ledger;
    private final WalletId id;
    private final Account cash;
    private final Account liquidity;
    private final Account position;
    private final List<Account> accounts;

    Wallet(final Ledger ledger, final WalletId id) {

        this.ledger = ledger;
        this.id = id;

        final var ledgerId = this.ledger.id();
        this.cash = new Account(AccountIds.cash(this.id, ledgerId), AccountCode.CASH);
        this.liquidity = new Account(AccountIds.liquidity(this.id, ledgerId), AccountCode.LIQUIDITY);
        this.position = new Account(AccountIds.position(this.id, ledgerId), AccountCode.POSITION);
        this.accounts = List.of(this.cash, this.liquidity, this.position);
    }

    public WalletId id() {

        return this.id;
    }

    public List<Account> accounts() {

        return this.accounts;
    }

    public Account account(final BigInteger id) {

        for (final var account : this.accounts) {
            if (account.id().equals(id)) {
                return account;
            }
        }

        throw new IllegalStateException("Unexpected account " + id + " for wallet " + this.id);
    }

    public Ledger ledger() {

        return this.ledger;
    }

    public Account cash() {

        return this.cash;
    }

    public Account liquidity() {

        return this.liquidity;
    }

    public Account position() {

        return this.position;
    }

    public AccountReceipt create(final String userData1, final String userData2, final String userData3)
        throws DuplicateWalletIdException {

        final var metadata = UserData.fingerprint(userData1, userData2, userData3);

        return AccountFunction.createWallet(this, metadata);
    }

    public CashReceipt deposit(final BigDecimal amount, final String userData1, final String userData2,
                               final String userData3)
        throws WalletIdNotFoundException, CashBalanceLimitExceededException {

        final var metadata = UserData.fingerprint(userData1, userData2, userData3);

        return CashFunction.deposit(this, amount, metadata);
    }

    public CashReceipt withdraw(final BigDecimal amount, final String userData1, final String userData2,
                                final String userData3)
        throws WalletIdNotFoundException, InsufficientCashException {

        final var metadata = UserData.fingerprint(userData1, userData2, userData3);

        return CashFunction.withdraw(this, amount, metadata);
    }

    public LiquidityReceipt allocate(final BigDecimal amount, final String userData1, final String userData2,
                                      final String userData3)
        throws WalletIdNotFoundException, InsufficientCashException {

        final var metadata = UserData.fingerprint(userData1, userData2, userData3);

        return LiquidityFunction.allocate(this, amount, metadata);
    }

    public LiquidityReceipt release(final BigDecimal amount)
        throws WalletIdNotFoundException, InsufficientLiquidityException, CashBalanceLimitExceededException {

        return LiquidityFunction.release(this, amount);
    }

    public CashReceipt recoverCashReceipt(final WalletOperationId operation) throws InterruptedException {

        return CashFunction.recover(this, operation);
    }

    public LiquidityReceipt recoverLiquidityReceipt(final WalletOperationId operation) throws InterruptedException {

        return LiquidityFunction.recover(this, operation);
    }

    public ReservationReceipt reserve(final Wallet destination, final BigDecimal amount,
                                     final String userData1, final String userData2, final String userData3)
        throws InsufficientLiquidityException, WalletIdNotFoundException {

        return this.reserve(TransferIds.newReservation(), destination, amount, userData1, userData2, userData3);
    }

    public ReservationReceipt reserve(final WalletOperationId id, final Wallet destination,
                                      final BigDecimal amount, final String userData1,
                                      final String userData2, final String userData3)
        throws InsufficientLiquidityException, WalletIdNotFoundException {

        final var metadata = UserData.fingerprint(userData1, userData2, userData3);

        return LiquidityFunction.reserve(this, destination, id, amount, metadata);
    }

    public BalanceReceipt balance() throws WalletIdNotFoundException {

        return AccountFunction.balance(this);
    }

    public BalanceReceipt snapshot(final long timestamp) throws WalletIdNotFoundException {

        return AccountFunction.snapshot(this, timestamp);
    }

    public BigDecimal positionAt(final long timestamp) throws WalletIdNotFoundException {

        return PositionFunction.positionAt(this, timestamp);
    }
}
