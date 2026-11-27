package dev.aponder.schemfoundry.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.ChunkPosition;
import dev.aponder.schemfoundry.api.protection.PositionVisitor;
import dev.aponder.schemfoundry.api.protection.ProtectionAction;
import dev.aponder.schemfoundry.api.protection.ProtectionQuery;
import dev.aponder.schemfoundry.api.protection.ProtectionResult.Decision;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class AbstractPositionProviderTest {
    /** Claim "A" covers x < 10 and allows only placing; "B" covers 10 <= x < 20 and allows everything. */
    static final class Fake extends AbstractPositionProvider {
        final List<String> checks = new ArrayList<>();
        boolean unclaimedAllowed = true;

        @Override
        public String id() {
            return "fake";
        }

        @Override
        protected Claim claimAt(Player player, World world, int x, int y, int z) {
            return x < 10 ? new Claim("A", "claim A") : x < 20 ? new Claim("B", "claim B") : null;
        }

        @Override
        protected boolean allowed(Player player, Claim claim, boolean breaking, Location at) {
            checks.add(claim.key() + (breaking ? ":break" : ":place"));
            return claim.key().equals("B") || !breaking;
        }

        @Override
        protected boolean allowUnclaimed() {
            return unclaimedAllowed;
        }
    }

    static ProtectionQuery query(Map<ProtectionAction, List<int[]>> positions) {
        World w = mock(World.class);
        return new ProtectionQuery() {
            @Override
            public World world() { return w; }

            @Override
            public BlockBounds bounds() { return new BlockBounds(0, 0, 0, 30, 1, 1); }

            @Override
            public Set<ChunkPosition> chunks() { return Set.of(); }

            @Override
            public long count(ProtectionAction a) { return positions.getOrDefault(a, List.of()).size(); }

            @Override
            public void forEach(ProtectionAction a, PositionVisitor v) {
                for (int[] p : positions.getOrDefault(a, List.of())) {
                    if (!v.visit(p[0], p[1], p[2])) {
                        return;
                    }
                }
            }
        };
    }

    @Test
    void placingInAPlaceOnlyClaimIsAllowedAndCheckedOncePerClaim() {
        Fake f = new Fake();
        var r = f.check(mock(Player.class), query(Map.of(ProtectionAction.PLACE,
                List.of(new int[] {1, 0, 0}, new int[] {2, 0, 0}, new int[] {12, 0, 0}, new int[] {25, 0, 0}))));
        assertEquals(Decision.ALLOW, r.decision());
        assertEquals(List.of("A:place", "B:place"), f.checks);
    }

    @Test
    void breakingOrReplacingInAPlaceOnlyClaimIsDenied() {
        assertEquals(Decision.DENY, new Fake().check(mock(Player.class),
                query(Map.of(ProtectionAction.BREAK, List.of(new int[] {3, 0, 0})))).decision());
        Fake f = new Fake();
        assertEquals(Decision.DENY, f.check(mock(Player.class),
                query(Map.of(ProtectionAction.REPLACE, List.of(new int[] {3, 0, 0})))).decision());
        assertEquals(List.of("A:break"), f.checks);
    }

    @Test
    void unclaimedLandFollowsTheProviderSetting() {
        Fake f = new Fake();
        f.unclaimedAllowed = false;
        var r = f.check(mock(Player.class), query(Map.of(ProtectionAction.PLACE, List.of(new int[] {25, 0, 0}))));
        assertEquals(Decision.DENY, r.decision());
    }

    @Test
    void entityPlacementNeedsPlacePermission() {
        Fake f = new Fake();
        assertEquals(Decision.ALLOW, f.check(mock(Player.class),
                query(Map.of(ProtectionAction.ENTITY_PLACE, List.of(new int[] {3, 0, 0})))).decision());
        assertEquals(List.of("A:place"), f.checks);
    }
}
