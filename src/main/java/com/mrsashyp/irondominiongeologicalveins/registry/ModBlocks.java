package com.mrsashyp.irondominiongeologicalveins.registry;

import com.mrsashyp.irondominiongeologicalveins.IronDominionGeologicalVeins;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, IronDominionGeologicalVeins.MOD_ID);

    public static final Supplier<Block> SURVEY_MARKER = BLOCKS.register(
            "survey_marker",
            () -> new Block(BlockBehaviour.Properties.of().strength(0.2F).noOcclusion().noCollission())
    );

    private ModBlocks() {
    }
}
