package dev.aponder.schemfoundry.item;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PendingDeliveriesTest {
    @TempDir
    Path dir;

    @Test
    void queuedItemsSurviveRestart() throws Exception {
        UUID p = UUID.randomUUID();
        PendingDeliveries d = new PendingDeliveries(dir.resolve("p.json"));
        PendingDeliveries.Entry e = new PendingDeliveries.Entry();
        e.type = "BLUEPRINT";
        e.blueprintId = "lab";
        e.token = UUID.randomUUID().toString();
        d.add(p, e);
        d.add(p, e);
        PendingDeliveries reloaded = new PendingDeliveries(dir.resolve("p.json"));
        reloaded.load();
        assertEquals(2, reloaded.count(p));
        reloaded.set(p, List.of(e));
        assertEquals(1, reloaded.peek(p).size());
    }
}
