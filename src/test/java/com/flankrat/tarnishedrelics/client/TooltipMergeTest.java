package com.flankrat.tarnishedrelics.client;

import com.flankrat.tarnishedrelics.BuiltInData;
import com.flankrat.tarnishedrelics.data.Effect;
import com.flankrat.tarnishedrelics.data.TRData;
import com.flankrat.tarnishedrelics.relic.EffectTotal;
import com.flankrat.tarnishedrelics.relic.RelicTag;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The same effect from several affixes is one tooltip line with the total, on the real built-in affixes. */
class TooltipMergeTest {

    private static final ResourceLocation LEGENDARY = new ResourceLocation("tarnishedrelics", "legendary");
    private static TRData data;

    @BeforeAll
    static void load() {
        data = BuiltInData.data();
    }

    // affix name, roll, affix name, roll...
    private static List<String> lines(boolean shift, Object... affixRolls) {
        List<RelicTag.Rolled> affixes = new ArrayList<>();
        for (int i = 0; i < affixRolls.length; i += 2) {
            affixes.add(new RelicTag.Rolled(data.affixes().get(new ResourceLocation("tarnishedrelics", (String) affixRolls[i])),
                    ((Number) affixRolls[i + 1]).doubleValue()));
        }
        return RelicTooltips.effectLines(EffectTotal.of(affixes, LEGENDARY, EquipmentSlot.MAINHAND), EquipmentSlot.MAINHAND, shift)
                .stream().map(String::valueOf).toList();
    }

    private static String only(List<String> lines, String key) {
        List<String> found = lines.stream().filter(l -> l.contains("'tarnishedrelics.effect." + key)).toList();
        assertEquals(1, found.size(), key + " lines in " + lines);
        return found.get(0);
    }

    // the hoe a player found (Belvane, Doom of the Drowned): three mining speed lines and three wear lines
    private static final Object[] BELVANE = {"legendary_mountainheart", 0.9, "legendary_delvers_resolve", 0.15,
            "unique_deep_delver", 0.87, "efficient", 0.95, "drawback_brittle", 0.85};

    @Test
    void theFoundHoeHasThreeLines() {
        List<String> lines = lines(false, BELVANE);
        assertEquals(3, lines.size(), lines.toString());
        // speed 0.77 + 0.761 + 0.49, wear 0.58 + 0.5 - 0.33
        assertTrue(only(lines, "break_speed").contains("+202%"), lines.toString());
        assertTrue(only(lines, "durability").contains("+75%"), lines.toString());
    }

    // Shift: the range and roll of the total. Speed 0.5+0.5+0.3 to 0.8+0.8+0.5; the drawback's range counts as well
    @Test
    void rangeAndRollAreOfTheTotal() {
        String speed = only(lines(true, BELVANE), "break_speed");
        assertTrue(speed.contains("+130%") && speed.contains("+210%") && speed.contains("90%"), speed);   // 0.721 / 0.8
        String wear = only(lines(true, "unique_deep_delver", 0, "drawback_brittle", 0.5), "durability");
        assertTrue(wear.contains("+10%") && wear.contains("+0%") && wear.contains("+20%") && wear.contains("50%"), wear);
    }

    // Bug: the same hoe without its drawback said "+58%" and "+50%" and never wore; and a total must not say 108%
    @Test
    void fullWearResistanceSaysUnbreakable() {
        for (boolean shift : new boolean[]{false, true}) {
            String wear = only(lines(shift, "legendary_mountainheart", 0.9, "unique_deep_delver", 0.87), "durability");
            assertTrue(wear.contains("durability.unbreakable") && !wear.contains("108%") && !wear.contains("110%"), wear);
        }
    }

    // only a real 100% is unbreakable: 99.7% used to round up to "+100%"
    @Test
    void almostUnbreakableIsNot() {
        Effect e = Effect.parse(JsonParser.parseString("{\"type\": \"durability\", \"value\": 0.5}").getAsJsonObject());
        String almost = String.valueOf(RelicTooltips.describe(e, 0.997));
        assertTrue(almost.contains("+99%") && !almost.contains("unbreakable"), almost);
        assertTrue(String.valueOf(RelicTooltips.describe(e, 1)).contains("unbreakable"));
    }

    // different things stay apart: all damage and damage against undead; mining speed with a condition
    @Test
    void differentEffectsAreNotMerged() {
        assertEquals(2, lines(false, "legendary_wrath", 0.5, "of_smiting", 0.5).stream().filter(l -> l.contains("damage_vs")).count());
        List<String> speed = lines(false, "legendary_deepcore", 0.5, "efficient", 0.5);
        assertTrue(speed.stream().anyMatch(l -> l.contains("deepcore.0")) && speed.stream().anyMatch(l -> l.contains("effect.break_speed")), speed.toString());
        // a 25% chance of fire and an always-on one work on their own
        assertEquals(2, lines(false, "of_embers", 0.5, "legendary_inferno", 0.5).stream().filter(l -> l.contains("on_hit_fire")).count());
    }

    @Test
    void samePassiveEffectShowsOnce() {
        only(lines(false, "of_night_sight", 0, "unique_prospector", 0), "passive_effect");
    }

    // looting is rounded per affix, like the game does it
    @Test
    void lootingLevelsAddUp() {
        assertTrue(only(lines(false, "legendary_plunder", 1, "unique_soulreaver", 0, "of_plunder", 0), "looting").contains("+4"));
    }
}
