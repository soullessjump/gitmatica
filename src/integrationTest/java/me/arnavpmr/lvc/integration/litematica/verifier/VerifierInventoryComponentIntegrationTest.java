package me.arnavpmr.lvc.integration.litematica.verifier;

import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.DetectedVersion;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

public final class VerifierInventoryComponentIntegrationTest
{
    private static final HolderOwner<Enchantment> ENCHANTMENT_OWNER = new HolderOwner<>()
    {
    };

    private VerifierInventoryComponentIntegrationTest()
    {
    }

    public static void runAll()
    {
        SharedConstants.setVersion(DetectedVersion.BUILT_IN);
        Bootstrap.bootStrap();

        for (Item item : List.of(Items.DIAMOND_SWORD, Items.SHULKER_BOX, Items.DIAMOND, Items.STONE, Items.DIRT))
        {
            if (item.builtInRegistryHolder().areComponentsBound() == false)
            {
                item.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
            }
        }

        run("identical stacks with components match", VerifierInventoryComponentIntegrationTest::identicalStacksMatch);
        run("component-only changes mark the slot changed",
                VerifierInventoryComponentIntegrationTest::componentOnlyChangesAreChanged);
        run("count, type, added and removed slots keep their classification",
                VerifierInventoryComponentIntegrationTest::basicClassificationKept);
    }

    private static void identicalStacksMatch()
    {
        ItemStack expected = named(new ItemStack(Items.DIAMOND_SWORD), "Blade");
        assertDiff(VerifierInventorySlotDiff.MATCH, expected, expected.copy(), "copied stack");
    }

    private static void componentOnlyChangesAreChanged()
    {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        assertChanged(sword, stack -> named(stack, "Renamed"), "custom name");
        assertChanged(sword, stack -> with(stack, s -> s.set(DataComponents.LORE,
                new ItemLore(List.of(Component.literal("Old lore"))))), "lore");
        assertChanged(sword, stack -> with(stack, s -> s.set(DataComponents.DAMAGE, 12)), "damage");
        assertChanged(sword, stack -> enchanted(stack, 3), "enchantments");
        assertChanged(enchanted(sword, 1), stack -> enchanted(stack, 2), "enchantment level");

        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        ItemStack filled = with(shulker, s -> s.set(DataComponents.CONTAINER,
                ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 4)))));
        assertChanged(shulker, stack -> filled.copy(), "container contents added");
        assertChanged(filled, stack -> with(stack, s -> s.set(DataComponents.CONTAINER,
                ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 5))))), "container contents changed");
    }

    private static void basicClassificationKept()
    {
        ItemStack stone = new ItemStack(Items.STONE, 5);
        assertDiff(VerifierInventorySlotDiff.CHANGED, stone, new ItemStack(Items.STONE, 6), "count");
        assertDiff(VerifierInventorySlotDiff.CHANGED, stone, new ItemStack(Items.DIRT, 5), "type");
        assertDiff(VerifierInventorySlotDiff.ADDED, ItemStack.EMPTY, stone, "added");
        assertDiff(VerifierInventorySlotDiff.REMOVED, stone, ItemStack.EMPTY, "removed");
        assertDiff(VerifierInventorySlotDiff.MATCH, ItemStack.EMPTY, ItemStack.EMPTY, "both empty");
    }

    private static void assertChanged(ItemStack expected, UnaryOperator<ItemStack> change, String label)
    {
        ItemStack found = change.apply(expected.copy());
        assertDiff(VerifierInventorySlotDiff.CHANGED, expected, found, label);
        assertDiff(VerifierInventorySlotDiff.CHANGED, found, expected, label + " (reversed)");
    }

    private static void assertDiff(VerifierInventorySlotDiff expectedDiff, ItemStack expected, ItemStack found, String label)
    {
        VerifierInventorySlotDiff actual = VerifierInventoryPreview.classify(expected, found);

        if (actual != expectedDiff)
        {
            throw new AssertionError(label + ": expected " + expectedDiff + " but was " + actual);
        }
    }

    private static ItemStack named(ItemStack stack, String name)
    {
        return with(stack, s -> s.set(DataComponents.CUSTOM_NAME, Component.literal(name)));
    }

    private static ItemStack enchanted(ItemStack stack, int level)
    {
        Holder<Enchantment> sharpness = Holder.Reference.createStandAlone(ENCHANTMENT_OWNER, Enchantments.SHARPNESS);
        ItemEnchantments.Mutable enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        enchantments.set(sharpness, level);
        return with(stack, s -> s.set(DataComponents.ENCHANTMENTS, enchantments.toImmutable()));
    }

    private static ItemStack with(ItemStack stack, java.util.function.Consumer<ItemStack> change)
    {
        ItemStack copy = stack.copy();
        change.accept(copy);
        return copy;
    }

    private static void run(String name, Runnable test)
    {
        try
        {
            test.run();
            System.out.println("[PASS] " + name);
        }
        catch (Throwable throwable)
        {
            System.err.println("[FAIL] " + name);
            throw throwable;
        }
    }
}
