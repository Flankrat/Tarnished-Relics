package com.flankrat.tarnishedrelics.relic;

import com.flankrat.tarnishedrelics.data.Effect;
import com.flankrat.tarnishedrelics.data.ValueSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;

/**
 * The same effect from more than one of a relic's affixes, added up into one: three "mining speed" rolls are one total.
 * Used for the tooltip's lines and the item's stat lines, so each says what the relic really gives.
 * <p>
 * Effects are the same when everything but their value is: type, targets or damage types, blocks, conditions, slot, own
 * tooltip. "+20% damage" and "+20% damage against undead" stay two lines. Kept apart too: effects with a "chance" (each
 * rolls on its own, so there's no one number for them), on-hit potion effects and fire (they don't add up: the
 * strongest or longest counts) and functions. The same passive effect twice is the stronger one, as in the game.
 */
public final class EffectTotal {

    /** One affix's share: its rolled value and the range that was rolled in. key: a name for it that never changes. */
    private record Part(double value, ValueSpec.Range range, String key) {
    }

    private Effect effect;
    private final List<Part> parts = new ArrayList<>();

    private EffectTotal(Effect effect) {
        this.effect = effect;
    }

    /** A single effect, not merged with anything. */
    public static EffectTotal single(Effect e, @Nullable ResourceLocation rarity, double roll) {
        EffectTotal t = new EffectTotal(e);
        t.parts.add(part(e, rarity, roll, ""));
        return t;
    }

    /** All effects of these affixes, the same ones merged, in the order they first appear. own: the relic's own slot. */
    public static List<EffectTotal> of(List<RelicTag.Rolled> affixes, @Nullable ResourceLocation rarity, @Nullable EquipmentSlot own) {
        Map<Object, EffectTotal> out = new LinkedHashMap<>();
        for (RelicTag.Rolled rolled : affixes) {
            List<Effect> effects = rolled.affix().effects();
            for (int i = 0; i < effects.size(); i++) {
                Effect e = effects.get(i);
                EffectTotal t = out.computeIfAbsent(sameness(e, own), k -> new EffectTotal(e));
                t.parts.add(part(e, rarity, rolled.roll(), rolled.affix().id() + ":" + i));
                if (e.amplifier > t.effect.amplifier) t.effect = e;   // passive effects: the stronger one counts
            }
        }
        return List.copyOf(out.values());
    }

    private static Part part(Effect e, @Nullable ResourceLocation rarity, double roll, String key) {
        return new Part(e.value.get(rarity, roll), e.value.rangeFor(rarity), key);
    }

    // equal for effects that merge; an effect that never merges gets an object equal to nothing else
    private static Object sameness(Effect e, @Nullable EquipmentSlot own) {
        boolean adds = e.type.number && e.type != Effect.Type.ON_HIT_FIRE;
        if (!(adds || e.type == Effect.Type.PASSIVE_EFFECT) || e.conditions.chance() < 1) return new Object();
        return Arrays.asList(e.type, e.attribute, e.operation, e.targets, e.damageTypes, e.blocks, e.mobEffect,
                e.slot != null ? e.slot : own, e.json.get("conditions"), e.json.get("tooltip"), e.json.get("hidden"));
    }

    /** What the effect is (its value is only one affix's share: use {@link #value}). */
    public Effect effect() {
        return effect;
    }

    /** The first affix's id and effect number: stays the same for the same item. */
    public String key() {
        return parts.get(0).key;
    }

    /** What all of them give together. */
    public double value() {
        return total(p -> p.value);
    }

    /** What the worst and the best possible rolls of all of them would give together. */
    public double worst() {
        return total(p -> effect.type.worst(p.range.min(), p.range.max()));
    }

    public double best() {
        return total(p -> effect.type.best(p.range.min(), p.range.max()));
    }

    /** False for fixed numbers and effects without one: there's no roll to show. */
    public boolean rolled() {
        return effect.type.number && parts.stream().anyMatch(p -> p.range.min() != p.range.max());
    }

    /** How good the rolls are together: 0 the worst possible, 1 the best. Only when {@link #rolled}. */
    public double quality() {
        double worst = 0, best = 0, value = 0;
        for (Part p : parts) {
            worst += effect.type.worst(p.range.min(), p.range.max());
            best += effect.type.best(p.range.min(), p.range.max());
            value += p.value;
        }
        return (value - worst) / (best - worst);
    }

    private double total(ToDoubleFunction<Part> of) {
        // multiply_total modifiers multiply each other: +20% and -12% are 1.2 x 0.88 = +5.6%
        if (effect.type == Effect.Type.ATTRIBUTE && effect.operation == AttributeModifier.Operation.MULTIPLY_TOTAL && parts.size() > 1) {
            double product = 1;
            for (Part p : parts) product *= 1 + of.applyAsDouble(p);
            return product - 1;
        }
        double sum = 0;
        for (Part p : parts) {
            double v = of.applyAsDouble(p);
            // looting is whole levels, rounded per affix (RelicEffects.onLooting): 1.4 and 1.4 are +2, not +3
            sum += effect.type == Effect.Type.LOOTING ? Math.round(v) : v;
        }
        return sum;
    }
}
