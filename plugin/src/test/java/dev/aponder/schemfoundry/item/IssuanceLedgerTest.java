package dev.aponder.schemfoundry.item;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aponder.schemfoundry.item.IssuanceLedger.State;
import dev.aponder.schemfoundry.item.IssuanceLedger.Status;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IssuanceLedgerTest {
    @TempDir
    Path dir;
    IssuanceLedger ledger;
    final UUID token = UUID.randomUUID();
    final UUID player = UUID.randomUUID();

    @BeforeEach
    void setUp() throws Exception {
        ledger = new IssuanceLedger(dir.resolve("ledger.json"));
        ledger.load();
    }

    @Test
    void unknownTokensAreRejected() {
        assertEquals(Status.UNKNOWN, ledger.check(UUID.randomUUID(), "lab", player));
    }

    @Test
    void singleUseLifecycle() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 1);
        UUID dep = UUID.randomUUID();
        assertEquals(Status.OK, ledger.reserve(token, "lab", player, dep));
        assertEquals(Status.RESERVED, ledger.reserve(token, "lab", player, UUID.randomUUID()), "no double reservation");
        assertTrue(ledger.redeem(token, dep, player, "lab"));
        assertEquals(State.EXHAUSTED, ledger.get(token).state);
        assertEquals(Status.EXHAUSTED, ledger.reserve(token, "lab", player, UUID.randomUUID()), "no double redemption");
        assertFalse(ledger.redeem(token, dep, player, "lab"), "redeem is not repeatable");
        assertEquals(1, ledger.usage(player, "lab"));
    }

    @Test
    void releaseRestoresTokenOnlyForTheHolder() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 1);
        UUID dep = UUID.randomUUID();
        ledger.reserve(token, "lab", player, dep);
        assertFalse(ledger.release(token, UUID.randomUUID()));
        assertTrue(ledger.release(token, dep));
        assertEquals(Status.OK, ledger.check(token, "lab", player));
    }

    @Test
    void multiUseCountsDown() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 3);
        for (int i = 0; i < 3; i++) {
            UUID dep = UUID.randomUUID();
            assertEquals(Status.OK, ledger.reserve(token, "lab", player, dep));
            assertTrue(ledger.redeem(token, dep, player, "lab"));
        }
        assertEquals(Status.EXHAUSTED, ledger.check(token, "lab", player));
    }

    @Test
    void unlimitedTokensStillPreventConcurrentUse() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 0);
        UUID dep = UUID.randomUUID();
        ledger.reserve(token, "lab", player, dep);
        assertEquals(Status.RESERVED, ledger.check(token, "lab", player));
        ledger.redeem(token, dep, player, "lab");
        assertEquals(Status.OK, ledger.check(token, "lab", player));
    }

    @Test
    void ownerAndBlueprintAreEnforced() throws Exception {
        ledger.issue(token, "lab", player, player, 1L, 1);
        assertEquals(Status.WRONG_OWNER, ledger.check(token, "lab", UUID.randomUUID()));
        assertEquals(Status.WRONG_BLUEPRINT, ledger.check(token, "house", player));
    }

    @Test
    void revokedTokensCannotBeUsed() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 1);
        ledger.revoke(token);
        assertEquals(Status.REVOKED, ledger.check(token, "lab", player));
    }

    @Test
    void stateSurvivesReload() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 1);
        UUID dep = UUID.randomUUID();
        ledger.reserve(token, "lab", player, dep);
        IssuanceLedger reloaded = new IssuanceLedger(dir.resolve("ledger.json"));
        reloaded.load();
        assertEquals(Status.RESERVED, reloaded.check(token, "lab", player));
        assertTrue(reloaded.redeem(token, dep, player, "lab"));
    }

    @Test
    void concurrentReservationsAdmitExactlyOne() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 1);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Status>> results = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            results.add(pool.submit(() -> {
                go.await();
                return ledger.reserve(token, "lab", player, UUID.randomUUID());
            }));
        }
        go.countDown();
        int ok = 0;
        for (Future<Status> f : results) {
            if (f.get() == Status.OK) {
                ok++;
            }
        }
        pool.shutdown();
        assertEquals(1, ok);
    }

    @Test
    void changesAreAppendedNotRewritten() throws Exception {
        for (int i = 0; i < 50; i++) {
            ledger.issue(UUID.randomUUID(), "lab", null, player, 1L, 1);
        }
        java.nio.file.Path log = dir.resolve("ledger.json.log");
        assertEquals(50, Files.readAllLines(log).size(), "one line per change");
        assertFalse(Files.exists(dir.resolve("ledger.json")), "no full snapshot rewrite per change");
    }

    @Test
    void logReplaysAfterRestartIncludingUsage() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 2);
        UUID dep = UUID.randomUUID();
        ledger.reserve(token, "lab", player, dep);
        ledger.redeem(token, dep, player, "lab");
        IssuanceLedger reloaded = new IssuanceLedger(dir.resolve("ledger.json"));
        reloaded.load();
        assertEquals(1, reloaded.get(token).used);
        assertEquals(State.ACTIVE, reloaded.get(token).state);
        assertEquals(1, reloaded.usage(player, "lab"));
        assertTrue(reloaded.lastUse(player, "lab") > 0);
    }

    @Test
    void halfWrittenLastLineFromACrashIsIgnored() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 1);
        ledger.close(); // folds the change into the snapshot
        UUID second = UUID.randomUUID();
        Files.writeString(dir.resolve("ledger.json.log"), "{\"t\":\"" + second
                + "\",\"r\":{\"blueprintId\":\"lab\",\"maxUses\":1,\"state\":\"ACTIVE\"}}\n{\"t\":\"broken");
        IssuanceLedger reloaded = new IssuanceLedger(dir.resolve("ledger.json"));
        reloaded.load();
        assertEquals(Status.OK, reloaded.check(token, "lab", player));
        assertEquals(Status.OK, reloaded.check(second, "lab", player), "complete lines before the broken one replay");
    }

    @Test
    void corruptionInTheMiddleOfTheLogFailsLoudly() throws Exception {
        Files.writeString(dir.resolve("ledger.json.log"), "{bad\n{\"t\":\"" + token + "\",\"r\":null}\n");
        IssuanceLedger bad = new IssuanceLedger(dir.resolve("ledger.json"));
        assertThrows(java.io.IOException.class, bad::load);
    }

    @Test
    void compactionFoldsTheLogIntoTheSnapshot() throws Exception {
        for (int i = 0; i < IssuanceLedger.COMPACT_EVERY + 5; i++) {
            ledger.issue(UUID.randomUUID(), "lab", null, player, 1L, 1);
        }
        assertTrue(Files.exists(dir.resolve("ledger.json")));
        assertEquals(5, Files.readAllLines(dir.resolve("ledger.json.log")).size());
        IssuanceLedger reloaded = new IssuanceLedger(dir.resolve("ledger.json"));
        reloaded.load();
        assertEquals(IssuanceLedger.COMPACT_EVERY + 5, reloaded.size());
    }

    @Test
    void closeCompacts() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 1);
        ledger.close();
        assertFalse(Files.exists(dir.resolve("ledger.json.log")));
        IssuanceLedger reloaded = new IssuanceLedger(dir.resolve("ledger.json"));
        reloaded.load();
        assertEquals(1, reloaded.size());
    }

    @Test
    void orphanedReservationsAreReleased() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 1);
        UUID known = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        ledger.issue(other, "lab", null, player, 1L, 1);
        ledger.reserve(token, "lab", player, UUID.randomUUID());
        ledger.reserve(other, "lab", player, known);
        assertEquals(1, ledger.releaseOrphans(java.util.Set.of(known.toString())));
        assertEquals(Status.OK, ledger.check(token, "lab", player));
        assertEquals(Status.RESERVED, ledger.check(other, "lab", player));
    }

    @Test
    void failedWriteIsRolledBack() throws Exception {
        ledger.issue(token, "lab", null, player, 1L, 1);
        ledger.close();
        // Make the log path a directory so the next append fails.
        Files.createDirectories(dir.resolve("ledger.json.log"));
        assertThrows(java.io.IOException.class, () -> ledger.reserve(token, "lab", player, UUID.randomUUID()));
        assertEquals(Status.OK, ledger.check(token, "lab", player), "the in-memory change was undone");
    }

    @Test
    void corruptLedgerFailsLoudly() throws Exception {
        Files.writeString(dir.resolve("bad.json"), "{not json");
        IssuanceLedger bad = new IssuanceLedger(dir.resolve("bad.json"));
        assertThrows(java.io.IOException.class, bad::load);
    }
}
