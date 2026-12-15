package com.huidu.villagersdelight.core;

import java.util.List;

public final class ServerCompatibilityCheck {
    public static void main(String[] args) throws Exception {
        var field = VillagersDelightPlugin.class.getDeclaredField("NMS_CANDIDATES");
        field.setAccessible(true);
        var candidates = (List<?>) field.get(null);
        for (String version : List.of("1.21.5", "1.21.6", "1.21.7", "1.21.8", "1.21.9", "1.21.10", "1.21.11",
                "26.1.2", "26.2", "26.3")) {
            assert matchingLayers(candidates, version) == 1 : version;
        }
        for (String version : List.of("1.21.4", "1.21.50", "1.21.110", "27.1", "")) {
            assert matchingLayers(candidates, version) == 0 : version;
        }
        assert matchingLayers(candidates, null) == 0;
        for (String version : List.of("1.21.9", "1.21.10")) {
            assertLayer(candidates, version, "impl215", "net.minecraft.world.entity.npc.Villager");
        }
        assertLayer(candidates, "1.21.11", "impl1211", "net.minecraft.world.entity.npc.villager.Villager");
        assert PickupEnabler.packMetadata("1.21.5-R0.1-SNAPSHOT").contains("\"pack_format\":71");
        assert PickupEnabler.packMetadata("1.21.6").contains("\"pack_format\":80");
        for (String version : List.of("1.21.7-R0.1-SNAPSHOT", "1.21.8")) {
            assert PickupEnabler.packMetadata(version).contains("\"pack_format\":81");
        }
        for (String version : List.of("1.21.9", "1.21.10", "1.21.11", "26.1.2", "26.2", "26.3")) {
            assert PickupEnabler.packMetadata(version).contains("\"min_format\":88,\"max_format\":150");
        }
        System.out.println("VD version selection, NMS probes and pack metadata passed");
    }

    private static void assertLayer(List<?> candidates, String version, String layer, String villager)
            throws Exception {
        for (Object candidate : candidates) {
            var type = candidate.getClass();
            var matches = type.getDeclaredMethod("matchesServer", String.class);
            matches.setAccessible(true);
            if (!(Boolean) matches.invoke(candidate, version)) continue;
            var className = type.getDeclaredMethod("className");
            var required = type.getDeclaredMethod("requiredServerClasses");
            className.setAccessible(true);
            required.setAccessible(true);
            assert className.invoke(candidate).equals("com.huidu.villagersdelight." + layer + ".NmsVillagerAi")
                    : version + " selected " + className.invoke(candidate);
            assert ((List<?>) required.invoke(candidate)).contains(villager) : version + " must probe " + villager;
            return;
        }
        throw new AssertionError("No layer for " + version);
    }

    private static long matchingLayers(List<?> candidates, String version) throws Exception {
        long matches = 0;
        for (Object candidate : candidates) {
            var method = candidate.getClass().getDeclaredMethod("matchesServer", String.class);
            method.setAccessible(true);
            if ((Boolean) method.invoke(candidate, version)) matches++;
        }
        return matches;
    }
}
