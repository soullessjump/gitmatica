package me.arnavpmr.lvc.litematica.mixin.placement;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.util.WorldPlacingUtils;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import me.arnavpmr.lvc.litematica.overlay.LvcPlacementFrames;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;

/** Shows a turned project exactly as Gitmatica would write it, whatever Litematica's own mirror fixes are set to. */
@Mixin(WorldPlacingUtils.class)
abstract class MixinWorldPlacingUtils
{
    private static final String PLACE = "placeBlocksToProtoChunk";

    @WrapOperation(method = PLACE, at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/schematic/container/LitematicaBlockStateContainer;get(III)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState gitmatica$turnProjectBlock(LitematicaBlockStateContainer container, int x, int y, int z,
                                                         Operation<BlockState> original,
                                                         @Local(argsOnly = true) SchematicPlacement placement)
    {
        BlockState state = original.call(container, x, y, z);
        return LvcTrackingOverlayService.isSemanticTrackingPlacement(placement) ?
                LvcPlacementFrames.shownState(state, LvcPlacementFrames.of(placement).turn()) : state;
    }

    @WrapOperation(method = PLACE, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;mirror(Lnet/minecraft/world/level/block/Mirror;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState gitmatica$keepTurnedMirror(BlockState state, Mirror mirror, Operation<BlockState> original,
                                                         @Local(argsOnly = true) SchematicPlacement placement)
    {
        return LvcTrackingOverlayService.isSemanticTrackingPlacement(placement) ? state : original.call(state, mirror);
    }

    @WrapOperation(method = PLACE, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;rotate(Lnet/minecraft/world/level/block/Rotation;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState gitmatica$keepTurnedRotation(BlockState state, Rotation rotation, Operation<BlockState> original,
                                                           @Local(argsOnly = true) SchematicPlacement placement)
    {
        return LvcTrackingOverlayService.isSemanticTrackingPlacement(placement) ? state : original.call(state, rotation);
    }

    // Litematica's chest fix swaps the contents of the two halves; a project keeps contents with their block.
    @WrapOperation(method = PLACE, at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/malilib/config/options/ConfigBoolean;getBooleanValue()Z"))
    private static boolean gitmatica$keepChestContents(ConfigBoolean config, Operation<Boolean> original,
                                                       @Local(argsOnly = true) SchematicPlacement placement)
    {
        return original.call(config) && !(config == Configs.Generic.FIX_CHEST_MIRROR &&
                LvcTrackingOverlayService.isSemanticTrackingPlacement(placement));
    }
}
