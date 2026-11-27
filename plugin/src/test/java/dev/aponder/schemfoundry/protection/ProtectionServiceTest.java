package dev.aponder.schemfoundry.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.ChunkPosition;
import dev.aponder.schemfoundry.api.protection.PositionVisitor;
import dev.aponder.schemfoundry.api.protection.ProtectionAction;
import dev.aponder.schemfoundry.api.protection.ProtectionProvider;
import dev.aponder.schemfoundry.api.protection.ProtectionQuery;
import dev.aponder.schemfoundry.api.protection.ProtectionResult;
import dev.aponder.schemfoundry.api.protection.ProtectionResult.Decision;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.util.AuditLog;
import java.nio.file.Path;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProtectionServiceTest {
    @TempDir
    Path dir;
    Player player;
    ProtectionQuery query;
    Logger log = Logger.getLogger("t");

    @BeforeEach
    void setUp() {
        player = mock(Player.class);
        when(player.getName()).thenReturn("Alex");
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        query = new ProtectionQuery() {
            @Override
            public World world() { return world; }

            @Override
            public BlockBounds bounds() { return new BlockBounds(0, 0, 0, 1, 1, 1); }

            @Override
            public Set<ChunkPosition> chunks() { return Set.of(new ChunkPosition(0, 0)); }

            @Override
            public long count(ProtectionAction action) { return 1; }

            @Override
            public void forEach(ProtectionAction action, PositionVisitor visitor) {
                visitor.visit(0, 0, 0);
            }
        };
    }

    ProtectionService service(String yaml) throws Exception {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString(yaml);
        return new ProtectionService(new Settings(c, log), log, new AuditLog(dir.resolve("audit.log"), log));
    }

    static ProtectionProvider provider(String id, ProtectionResult r) {
        return new ProtectionProvider() {
            @Override
            public String id() { return id; }

            @Override
            public ProtectionResult check(Player p, ProtectionQuery q) { return r; }
        };
    }

    @Test
    void allProvidersMustAllow() throws Exception {
        ProtectionService s = service("");
        s.register(provider("a", ProtectionResult.allow("a")));
        assertEquals(Decision.ALLOW, s.check(player, query).decision());
        s.register(provider("b", ProtectionResult.deny("b", "claimed", null)));
        assertEquals("b", s.check(player, query).provider());
    }

    @Test
    void unknownResultsDenyByDefault() throws Exception {
        ProtectionService s = service("");
        s.register(provider("a", ProtectionResult.unknown("a", "?")));
        assertEquals(Decision.UNKNOWN, s.check(player, query).decision());
        ProtectionService lenient = service("protection:\n  deny-unknown-results: false\n");
        lenient.register(provider("a", ProtectionResult.unknown("a", "?")));
        assertEquals(Decision.ALLOW, lenient.check(player, query).decision());
    }

    @Test
    void throwingOrNullProvidersFailClosed() throws Exception {
        ProtectionService s = service("");
        s.register(new ProtectionProvider() {
            @Override
            public String id() { return "boom"; }

            @Override
            public ProtectionResult check(Player p, ProtectionQuery q) { throw new IllegalStateException("x"); }
        });
        assertEquals(Decision.DENY, s.check(player, query).decision());
        ProtectionService n = service("");
        n.register(provider("null", null));
        assertEquals(Decision.UNKNOWN, n.check(player, query).decision());
    }

    @Test
    void missingRequiredProviderDenies() throws Exception {
        ProtectionService s = service("protection:\n  required-providers: [worldguard]\n");
        assertEquals(Decision.DENY, s.check(player, query).decision());
        s.register(provider("worldguard", ProtectionResult.allow("worldguard")));
        assertEquals(Decision.ALLOW, s.check(player, query).decision());
    }

    @Test
    void failClosedAdapterAlwaysDenies() throws Exception {
        ProtectionService s = service("");
        s.register(new FailClosedProvider("factionsuuid", "old API"));
        assertEquals(Decision.DENY, s.check(player, query).decision());
    }

    @Test
    void bypassPermissionOnlyWorksWhenEnabled() throws Exception {
        when(player.hasPermission(ProtectionService.BYPASS_PERMISSION)).thenReturn(true);
        ProtectionService off = service("");
        off.register(provider("a", ProtectionResult.deny("a", "no", null)));
        assertEquals(Decision.DENY, off.check(player, query).decision(), "admin permission alone never bypasses");
        ProtectionService on = service("protection:\n  allow-bypass-permission: true\n");
        on.register(provider("a", ProtectionResult.deny("a", "no", null)));
        assertEquals(Decision.ALLOW, on.check(player, query).decision());
    }
}
