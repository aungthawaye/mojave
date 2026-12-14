package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.AccountBatch;
import com.tigerbeetle.AccountFlags;
import com.tigerbeetle.Client;
import com.tigerbeetle.CreateAccountStatus;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountCode;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

record AccountSet(Client client, int ledger, List<Entry> entries) {

    record Entry(BigInteger id, AccountCode role) { }

    List<Entry> missing() throws InterruptedException {

        final var ids = new IdBatch(this.entries.size());

        for (final var entry : this.entries) {
            ids.add(UInt128.asBytes(entry.id()));
        }

        final var accounts = this.client.lookupAccounts(ids);
        final var missing = new ArrayList<>(this.entries);

        while (accounts.next()) {

            final var id = UInt128.asBigInteger(accounts.getId());
            final var entry = this.entries.stream()
                .filter(candidate -> candidate.id().equals(id))
                .findFirst().orElseThrow();

            // LINKED describes the creation request, not the account's balance restrictions.
            if (accounts.getLedger() != this.ledger || accounts.getCode() != entry.role().code() ||
                (accounts.getFlags() & ~AccountFlags.LINKED) != entry.role().flags()) {
                throw new IllegalStateException("Incompatible TigerBeetle account " + id + " for " + entry.role());
            }

            missing.remove(entry);
        }

        return missing;
    }

    // An empty result indicates an ID collision. The caller must verify the complete set.
    OptionalLong create(final byte[] fingerprint) throws InterruptedException {

        final var batch = new AccountBatch(this.entries.size());

        for (final var entry : this.entries) {

            final var linked = batch.getLength() + 1 < this.entries.size();

            batch.add();
            batch.setId(UInt128.asBytes(entry.id()));
            batch.setLedger(this.ledger);
            batch.setCode(entry.role().code());
            batch.setFlags(entry.role().flags() | (linked ? AccountFlags.LINKED : 0));
            batch.setUserData128(fingerprint);
        }

        final var results = this.client.createAccounts(batch);

        if (results.getLength() != this.entries.size()) {
            throw new IllegalStateException("Incomplete TigerBeetle account creation response.");
        }

        long timestamp = 0;

        while (results.next()) {

            final var status = results.getStatus();

            if (status == CreateAccountStatus.LinkedEventFailed) {
                continue;
            }

            if (status == CreateAccountStatus.Exists || status == CreateAccountStatus.ExistsWithDifferentFlags ||
                status == CreateAccountStatus.ExistsWithDifferentUserData128 ||
                status == CreateAccountStatus.ExistsWithDifferentUserData64 ||
                status == CreateAccountStatus.ExistsWithDifferentUserData32 ||
                status == CreateAccountStatus.ExistsWithDifferentCode ||
                status == CreateAccountStatus.ExistsWithDifferentLedger) {
                return OptionalLong.empty();
            }

            if (status != CreateAccountStatus.Created) {
                throw new IllegalStateException("TigerBeetle account creation failed with " + status);
            }

            timestamp = results.getTimestamp();
        }

        if (timestamp == 0) {
            throw new IllegalStateException("TigerBeetle returned no account creation timestamp.");
        }

        return OptionalLong.of(timestamp);
    }
}
