package com.mrsashyp.irondominiongeologicalveins.registry;

import com.mrsashyp.irondominiongeologicalveins.IronDominionGeologicalVeins;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, IronDominionGeologicalVeins.MOD_ID);

    public static final Supplier<Item> SURVEY_MARKER = ITEMS.register(
            "survey_marker",
            () -> new BlockItem(ModBlocks.SURVEY_MARKER.get(), new Item.Properties())
    );

    private ModItems() {
    }
}
