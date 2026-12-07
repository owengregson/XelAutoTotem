package me.vexmc.xelautototem.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import com.mojang.blaze3d.platform.NativeImage;

/**
 * Reaches the address of an image's pixel memory.
 *
 * The settings screen is a picture the kernel paints every frame. Copying it
 * into the game's image one pixel at a time through the public setter costs a
 * bounds check and a call per pixel, a million or more per frame; with the
 * address the whole picture goes across in one block copy. The field has had
 * this name in every version since 1.17. Later versions also expose it through
 * a getter, but the accessor works on all of them alike.
 */
@Mixin(NativeImage.class)
public interface NativeImageAccessor {
	@Accessor("pixels")
	long xelautototem$pixels();
}
