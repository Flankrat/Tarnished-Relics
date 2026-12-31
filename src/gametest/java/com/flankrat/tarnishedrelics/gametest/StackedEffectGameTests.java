package com.flankrat.tarnishedrelics.gametest;

import com.flankrat.tarnishedrelics.TarnishedRelics;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** One relic with the same effect from more than one affix: the game does what the one merged tooltip line says. */
@GameTestHolder(TarnishedRelics.MODID)
@PrefixGameTestTemplate(false)
public class StackedEffectGameTests {

    // Bug: each thorns effect hit the attacker on its own, and the second hit landed in the hurt cooldown of the first:
    // only the bigger one counted. of_thorns (unique 15-30%, roll 1 = 30%) + aegis (20%) = 50% of 8 = 4 damage.
    @GameTest(template = "gametest/empty")
    public static void thornsOnOneItemAddUp(GameTestHelper helper) {
        ServerPlayer p = TestUtil.player(helper);
        try {
            Zombie z = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 3));
            z.setNoAi(true);
            z.getAttribute(Attributes.ARMOR).setBaseValue(0);
            p.setItemSlot(EquipmentSlot.HEAD, TestUtil.relic(Items.IRON_HELMET, "unique", "helmet", "head",
                    "tarnishedrelics:of_thorns", 1, "tarnishedrelics:unique_aegis", 0));
            // aegis also lowers the damage taken by 15% at roll 0, and thorns answers the lowered damage
            MinecraftForge.EVENT_BUS.post(new LivingHurtEvent(p, z.damageSources().mobAttack(z), 8));
            float lost = z.getMaxHealth() - z.getHealth(), expected = 8 * 0.85F * 0.5F;
            helper.assertTrue(Math.abs(lost - expected) < 0.01, "30% + 20% thorns did " + lost + " damage, expected " + expected);
            helper.succeed();
        } finally {
            TestUtil.remove(p);
        }
    }

    private static List<AttributeModifier> ours(ItemStack stack, EquipmentSlot slot, net.minecraft.world.entity.ai.attributes.Attribute a) {
        return stack.getAttributeModifiers(slot).get(a).stream().filter(m -> m.getName().equals("Tarnished Relics")).toList();
    }

    // Two affixes with the same stat gave two stat lines ("+2 Luck" twice); now one, with the total.
    // prospector (2-4, roll 0.5 = 3) + lucky (unique 2-3, roll 1 = 3) = 6 luck
    @GameTest(template = "gametest/empty")
    public static void sameAttributeIsOneModifier(GameTestHelper helper) {
        ItemStack pick = TestUtil.relic(Items.IRON_PICKAXE, "unique", "pickaxe", "mainhand",
                "tarnishedrelics:unique_prospector", 0.5, "tarnishedrelics:lucky", 1);
        List<AttributeModifier> luck = ours(pick, EquipmentSlot.MAINHAND, Attributes.LUCK);
        helper.assertTrue(luck.size() == 1, luck.size() + " luck lines, expected 1");
        helper.assertTrue(Math.abs(luck.get(0).getAmount() - 6) < 1e-6, "luck " + luck.get(0).getAmount() + ", expected 6");
        helper.succeed();
    }

    // multiply_total modifiers multiply each other, so their total isn't their sum: galeborn (+20% at roll 1) with
    // leaden (-12% at roll 0) is 1.2 x 0.88 = +5.6%, not +8%
    @GameTest(template = "gametest/empty")
    public static void multipliedAttributesKeepTheirTotal(GameTestHelper helper) {
        ItemStack boots = TestUtil.relic(Items.IRON_BOOTS, "legendary", "boots", "feet",
                "tarnishedrelics:legendary_galeborn", 1, "tarnishedrelics:drawback_leaden", 0);
        List<AttributeModifier> speed = ours(boots, EquipmentSlot.FEET, Attributes.MOVEMENT_SPEED);
        helper.assertTrue(speed.size() == 1, speed.size() + " speed lines, expected 1");
        helper.assertTrue(Math.abs(speed.get(0).getAmount() - 0.056) < 1e-6, "speed " + speed.get(0).getAmount() + ", expected 0.056");
        helper.succeed();
    }
}
