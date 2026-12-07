package com.flankrat.tarnishedrelics.gametest;

import com.flankrat.tarnishedrelics.TarnishedRelics;
import com.flankrat.tarnishedrelics.api.RelicIdentifiedEvent;
import com.flankrat.tarnishedrelics.data.TRData;
import com.flankrat.tarnishedrelics.relic.Roller;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static com.flankrat.tarnishedrelics.gametest.TestUtil.tr;

/**
 * RelicIdentifiedEvent (0.7.3): posted once when a smith identifies a relic (after paying), with the player, the
 * real item now in hand, the smith level the relic needed and the emeralds paid; not posted for just the price.
 */
@GameTestHolder(TarnishedRelics.MODID)
@PrefixGameTestTemplate(false)
public class IdentifiedEventGameTests {

    @GameTest(template = "gametest/empty")
    public static void identifyingPostsTheEventOnce(GameTestHelper helper) {
        Villager v = helper.spawn(EntityType.VILLAGER, new BlockPos(1, 1, 1));
        v.setNoAi(true);
        v.setVillagerData(v.getVillagerData().setProfession(VillagerProfession.WEAPONSMITH).setLevel(5));
        ItemStack relic = Roller.generate(RandomSource.create(7), TRData.get().rarities().get(tr("magic")),
                TRData.get().categories().get(tr("sword")));
        int level = Math.max(1, relic.getTag().getInt("Level")), cost = relic.getTag().getInt("Cost");
        ServerPlayer p = TestUtil.player(helper);
        p.setItemInHand(InteractionHand.MAIN_HAND, relic);
        p.getInventory().add(new ItemStack(Items.EMERALD, 64));

        // collect the events posted while this test runs (listener removed again in finally)
        List<RelicIdentifiedEvent> seen = new ArrayList<>();
        Consumer<RelicIdentifiedEvent> listener = seen::add;
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RelicIdentifiedEvent.class, listener);
        try {
            MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(p, InteractionHand.MAIN_HAND, v));
            helper.assertTrue(seen.isEmpty(), "posted when the smith only named the price");
            MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(p, InteractionHand.MAIN_HAND, v));
            helper.assertTrue(seen.size() == 1, "expected one event after paying, got " + seen.size());
            RelicIdentifiedEvent event = seen.get(0);
            helper.assertTrue(event.getPlayer() == p, "wrong player");
            helper.assertTrue(event.getSmith() == v, "wrong smith");
            helper.assertTrue(event.getStack() == p.getMainHandItem(), "the stack isn't the identified item in hand");
            helper.assertTrue(event.getSmithLevel() == level, "smith level " + event.getSmithLevel() + ", relic needs " + level);
            helper.assertTrue(event.getCost() == cost, "cost " + event.getCost() + ", relic costs " + cost);
            helper.succeed();
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
            TestUtil.remove(p);
        }
    }
}
