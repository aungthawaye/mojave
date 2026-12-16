package org.mojave.core.wallet.domain.command.transfer;

import lombok.RequiredArgsConstructor;
import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.ReservedTransfer;
import org.mojave.core.wallet.domain.model.Wallet;
import org.mojave.core.wallet.contract.exception.NonActiveWalletException;
import org.mojave.core.wallet.contract.exception.WalletCurrencyMismatchException;
import org.mojave.core.wallet.contract.exception.WalletIdNotFoundException;
import org.mojave.core.wallet.domain.repository.WalletRepository;
import org.mojave.scheme.rule.enums.wallet.WalletLifecycle;
import org.mojave.core.wallet.domain.model.TransferReservation;
import org.mojave.core.wallet.domain.repository.TransferReservationRepository;
import java.util.List;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.REQUIRES_NEW)
public class TransferReservationWriter {

    private final WalletRepository wallets;
    private final TransferReservationRepository reservations;

    @Write
    public TransferReservation request(final ReservedTransfer transfer, final Currency currency) {

        final var participants = this.wallets.findTransferWallets(transfer.source(), transfer.destination());

        validateWallet(participants, transfer.source(), currency);
        validateWallet(participants, transfer.destination(), currency);

        return this.reservations.save(new TransferReservation(transfer, currency));
    }

    @Write
    public void resolve(final TransferReservation reservation) {

        final var updated = this.reservations.resolveRequest(
            reservation.getId(), reservation.getRecVersion(), reservation.getStatus(), Instant.now());

        if (updated != 1) {
            throw new IllegalStateException("Reservation changed during processing " + reservation.getId());
        }
    }

    private static void validateWallet(final List<Wallet> wallets, final WalletId walletId,
                                       final Currency currency) {

        final var wallet = wallets.stream()
                                  .filter(candidate -> candidate.getId().equals(walletId))
                                  .findFirst()
                                  .orElseThrow(() -> new WalletIdNotFoundException(walletId));

        if (wallet.getLifecycle() != WalletLifecycle.ACTIVATED) {
            throw new NonActiveWalletException(wallet.getId(), wallet.getLifecycle());
        }

        if (wallet.getCurrency() != currency) {
            throw new WalletCurrencyMismatchException(
                wallet.getId(), wallet.getCurrency(), currency);
        }
    }

}
