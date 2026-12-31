package com.flankrat.tarnishedrelics.client;

import com.flankrat.tarnishedrelics.client.compat.TooltipOverhaulCompat;
import com.flankrat.tarnishedrelics.data.Effect;
import com.flankrat.tarnishedrelics.data.Legendary;
import com.flankrat.tarnishedrelics.data.IdOrTag;
import com.flankrat.tarnishedrelics.data.Rarity;
import com.flankrat.tarnishedrelics.data.TRData;
import com.flankrat.tarnishedrelics.data.ValueSpec;
import com.flankrat.tarnishedrelics.effect.SetBonuses;
import com.flankrat.tarnishedrelics.name.NameFallback;
import com.flankrat.tarnishedrelics.relic.EffectTotal;
import com.flankrat.tarnishedrelics.relic.RelicTag;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import javax.annotation.Nullable;

/**
 * Tooltip of an identified relic: its rarity under the name, then one line per effect that isn't a plain attribute
 * (attributes already show in the item's normal stat lines). The same effect from several affixes is one line with the
 * total ({@link EffectTotal}). Any effect can set "tooltip" (a lang key) to
 * use its own text, or "hidden": true to show nothing.
 */
public final class RelicTooltips {

    private RelicTooltips() {
    }

    /** The relic's tier name ("Unique") in the tier's color, or null if the stack isn't an identified relic. */
    @Nullable
    public static Component tierName(ItemStack stack) {
        CompoundTag relic = RelicTag.get(stack);
        return relic == null ? null : tierName(relic);
    }

    private static Component tierName(CompoundTag relic) {
        ResourceLocation rarityId = RelicTag.rarity(relic);
        Rarity rarity = rarityId == null ? null : TRData.get().rarities().get(rarityId);
        String rarityKey = rarity != null ? rarity.nameKey() : "tarnishedrelics.rarity.unknown";
        String fallback = rarityId != null ? NameFallback.title(rarityId.toString()) : "Relic";
        return Component.translatableWithFallback(rarityKey, fallback).withStyle(s -> s.withColor(relic.getInt("Color")));
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        CompoundTag relic = RelicTag.get(event.getItemStack());
        if (relic == null) return;
        List<Component> lines = new ArrayList<>();
        ResourceLocation rarityId = RelicTag.rarity(relic);
        // Tooltip Overhaul's rating line under the name already shows the tier
        if (!TooltipOverhaulCompat.showsRating()) lines.add(tierName(relic));
        // a legendary's lore lines (lang keys or plain text)
        var lore = relic.getList("Lore", Tag.TAG_STRING);
        for (int i = 0; i < lore.size(); i++) {
            String line = lore.getString(i);
            lines.add(Component.translatableWithFallback(line, line).withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
        }
        // Shift: every rolled number also shows its range and how good the roll is ("+3.4 attack damage (2 to 5, 47%
        // roll)"), so a great roll can be told from a bad one. Without Shift, a hint when there is any.
        boolean shift = Screen.hasShiftDown();
        List<EffectTotal> effects = EffectTotal.of(RelicTag.affixes(relic), rarityId, RelicTag.slot(relic));
        boolean anyRange = effects.stream().anyMatch(EffectTotal::rolled);
        lines.addAll(effectLines(effects, RelicTag.slot(relic), shift));
        setLines(relic, event.getItemStack(), lines);
        if (!shift && anyRange) lines.add(Component.translatable("tarnishedrelics.tooltip.hold_shift").withStyle(ChatFormatting.DARK_GRAY));
        event.getToolTip().addAll(Math.min(1, event.getToolTip().size()), lines);
    }

    /** The effects' lines. shift: with each one's range and roll. */
    static List<Component> effectLines(List<EffectTotal> effects, @Nullable EquipmentSlot own, boolean shift) {
        List<Component> lines = new ArrayList<>();
        for (EffectTotal total : effects) {
            Effect e = total.effect();
            Component roll = shift ? rollNote(total) : null;
            Component line = describe(e, total.value());
            // attributes are in vanilla's stat lines; with Shift they get a line here too, for their roll
            if (line == null && roll != null && e.type == Effect.Type.ATTRIBUTE) line = attributeLine(e, total.value());
            if (line == null) continue;
            if (roll != null) line = Component.empty().append(line).append(roll);
            // an effect that works from another slot says so (attributes already show "When in ...")
            if (e.slot != null && e.slot != own) {
                line = Component.empty().append(line).append(" ").append(Component.translatable("tarnishedrelics.effect.in_slot",
                        Component.translatable("tarnishedrelics.slot." + e.slot.getName())));
            }
            lines.add(Component.literal(" ").append(line).withStyle(ChatFormatting.BLUE));
        }
        return lines;
    }

    static Component describe(Effect e, double v) {
        if (e.json.has("hidden") && e.json.get("hidden").getAsBoolean()) return null;
        // a lang key, or plain text (the fallback is formatted with the same %1$s/%2$s)
        if (e.json.has("tooltip")) {
            String t = e.json.get("tooltip").getAsString();
            return Component.translatableWithFallback(t, t, e.type == Effect.Type.DURABILITY ? wearPercent(v) : percent(v), number(v));
        }
        String key = "tarnishedrelics.effect." + e.type.key();
        MutableComponent line = switch (e.type) {
            case ATTRIBUTE -> null;   // shown by vanilla's stat lines
            case DAMAGE_VS -> e.targets.isEmpty() ? Component.translatable(key + ".all", percent(v))
                    : Component.translatable(key, percent(v), names(e.targets));
            case DAMAGE_TAKEN -> e.damageTypes.isEmpty() ? Component.translatable(key + ".all", percent(v))
                    : Component.translatable(key, percent(v), names(e.damageTypes));
            case ON_HIT_EFFECT, ON_HURT_EFFECT -> Component.translatable(key + (e.onSelf ? ".self" : ""),
                    chance(e), effectName(e), number(e.duration / 20.0));
            case PASSIVE_EFFECT -> Component.translatable(key, effectName(e));
            case ON_HIT_FIRE -> Component.translatable(key, chance(e), number(v));
            case LOOTING -> Component.translatable(key, signed(Math.round(v)));
            // 100% or more: no wear ever gets through (RelicEffects.adjustWear)
            case DURABILITY -> v >= 1 ? Component.translatable(key + ".unbreakable") : Component.translatable(key, wearPercent(v));
            case FUNCTION -> null;    // only shown when it has its own "tooltip"
            default -> Component.translatable(key, percent(v));   // lifesteal, thorns, crits, break speed, xp
        };
        // "(sometimes)": it doesn't always work. A chance counts too, unless the line already says it ("35% chance on hit")
        boolean sometimes = e.conditions.hasOtherConditions() || (e.conditions.chance() < 1 && !showsChance(e.type));
        if (line != null && sometimes) line.append(Component.translatable("tarnishedrelics.effect.conditional"));
        return line;
    }

    // the effect types whose line starts with the chance
    private static boolean showsChance(Effect.Type type) {
        return type == Effect.Type.ON_HIT_EFFECT || type == Effect.Type.ON_HURT_EFFECT || type == Effect.Type.ON_HIT_FIRE;
    }

    /**
     * A legendary set piece: "Set: Dawnbreaker, Crest of the Dawn (1/2)" and the set bonus, in blue while the whole set
     * is on (what the player holds and wears, each in its own slot), in gray otherwise. Values use the main piece's
     * roll: this one's, or a worn main piece's; without either, the worst value "(up to" the best ")".
     */
    private static void setLines(CompoundTag relic, ItemStack stack, List<Component> lines) {
        ResourceLocation id = relic.contains("Legendary") ? ResourceLocation.tryParse(relic.getString("Legendary")) : null;
        if (id == null) return;
        Legendary set = null;
        for (Legendary l : TRData.get().legendaries().values()) {
            if (!l.setEffects().isEmpty() && (l.id().equals(id) || l.companions().contains(id))) set = l;
        }
        if (set == null) return;
        List<ResourceLocation> members = new ArrayList<>();
        members.add(set.id());
        members.addAll(set.companions());
        var player = Minecraft.getInstance().player;
        Map<ResourceLocation, ItemStack> worn = player != null ? SetBonuses.pieces(player) : Map.of();
        long have = members.stream().filter(worn::containsKey).count();
        boolean complete = have == members.size();
        MutableComponent names = Component.empty();
        for (int i = 0; i < members.size(); i++) {
            if (i > 0) names.append(", ");
            Legendary m = TRData.get().legendaries().get(members.get(i));
            names.append(m == null ? Component.literal(members.get(i).toString()) : Component.translatableWithFallback(m.name(), m.name()));
        }
        lines.add(Component.translatable("tarnishedrelics.tooltip.set", names, have, members.size()).withStyle(ChatFormatting.GOLD));
        ItemStack main = set.id().equals(id) ? stack : worn.get(set.id());
        ResourceLocation rarity = RelicTag.rarity(main != null ? RelicTag.get(main) : relic);
        for (Effect e : set.setEffects()) {
            ValueSpec.Range r = e.value.rangeFor(rarity);
            // no main piece to read a roll from: the worst value "(up to" the best ")" (for damage_taken the worst is
            // the higher number, so "-30% (up to -50%)", not "-50% (up to -30%)")
            double v = main != null ? e.value.get(rarity, SetBonuses.roll(main)) : e.type.worst(r.min(), r.max());
            Component line = e.type == Effect.Type.ATTRIBUTE ? attributeLine(e, v) : describe(e, v);
            if (line == null) continue;
            if (main == null && e.type.number && r.min() != r.max()) {
                line = Component.empty().append(line).append(Component.translatable("tarnishedrelics.tooltip.up_to", format(e, e.type.best(r.min(), r.max()))));
            }
            lines.add(Component.literal(" ").append(line).withStyle(complete ? ChatFormatting.BLUE : ChatFormatting.DARK_GRAY));
        }
    }

    /**
     * " (2 to 5, 47% roll)": the range the value was rolled in, from its worst to its best end, and how good the item's
     * value is in it (0% the worst, 100% the best), in the same units as the line. Usually the worst is the lowest
     * number, but for damage_taken it's the highest (-5% taken is worse than -10%), so going by the raw roll there
     * called the best value a 0% roll. Null for an effect without a rolled number (fixed values, potion effects,
     * functions).
     */
    @Nullable
    static Component rollNote(Effect e, @Nullable ResourceLocation rarity, double roll) {
        return rollNote(EffectTotal.single(e, rarity, roll));
    }

    /** The same for a merged effect: the range its affixes could give together, and how good their rolls are together. */
    @Nullable
    static Component rollNote(EffectTotal total) {
        if (!total.rolled()) return null;
        Effect e = total.effect();
        return Component.translatable("tarnishedrelics.tooltip.roll", format(e, total.worst()), format(e, total.best()),
                Math.round(total.quality() * 100) + "%").withStyle(ChatFormatting.DARK_GRAY);
    }

    // a value as its line shows it: a percent, except on-hit fire (seconds), looting (levels) and added attributes
    private static String format(Effect e, double v) {
        return switch (e.type) {
            case ON_HIT_FIRE -> number(v);
            case LOOTING -> signed(Math.round(v));
            case DURABILITY -> wearPercent(v);
            case ATTRIBUTE -> e.operation == AttributeModifier.Operation.ADDITION ? (v >= 0 ? "+" : "") + number(v) : percent(v);
            default -> percent(v);
        };
    }

    // an attribute's own line, for its roll ("+3.4 Attack Damage"; vanilla's stat lines show it otherwise)
    static Component attributeLine(Effect e, double v) {
        Attribute attribute = ForgeRegistries.ATTRIBUTES.getValue(e.attribute);
        Component name = attribute != null ? Component.translatable(attribute.getDescriptionId()) : Component.literal(String.valueOf(e.attribute));
        return Component.literal(format(e, v) + " ").append(name);
    }

    /**
     * A chance to resist wear: never past 100% (more does nothing), and 100% only when the item really can't wear:
     * 99.7% would round up to it, so it says 99%.
     */
    static String wearPercent(double v) {
        return v >= 1 ? "+100%" : percent(Math.max(-1, Math.min(0.99, v)));
    }

    private static String percent(double v) {
        long p = Math.round(v * 100);
        return (p >= 0 ? "+" : "") + p + "%";
    }

    private static String signed(long v) {
        return (v >= 0 ? "+" : "") + v;
    }

    private static String number(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    private static String chance(Effect e) {
        return Math.round(e.conditions.chance() * 100) + "%";
    }

    private static Component effectName(Effect e) {
        MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(e.mobEffect);
        MutableComponent name = effect != null ? effect.getDisplayName().copy() : Component.literal(String.valueOf(e.mobEffect));
        if (e.amplifier > 0) name.append(" ").append(Component.translatable("enchantment.level." + (e.amplifier + 1)));
        return name;
    }

    // "undead, arthropods": a lang key per id/tag (tarnishedrelics.target.<namespace>.<path>), else the path made readable
    private static <T> Component names(List<IdOrTag<T>> list) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) out.append(", ");
            ResourceLocation id = list.get(i).id();
            String fallback = id.getPath().substring(id.getPath().lastIndexOf('/') + 1).replace('_', ' ');
            out.append(Component.translatableWithFallback("tarnishedrelics.target." + id.getNamespace() + "." + id.getPath().replace('/', '.'), fallback));
        }
        return out;
    }
}
