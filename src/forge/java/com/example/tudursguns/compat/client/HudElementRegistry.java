package com.example.tudursguns.compat.client;

import com.example.tudursvehiclemod.compat.mc.client.DeltaTracker;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.NamedGuiOverlay;
import net.minecraftforge.eventbus.api.IEventBus;

/** Forge 1.20.1 stand-in for Fabric's HudElementRegistry (the parts this mod uses). Elements become
 * GUI overlays (RegisterGuiOverlaysEvent); a replaced vanilla element is cancelled in
 * RenderGuiOverlayEvent.Pre and its replacement drawn instead, with the original still callable. */
public final class HudElementRegistry {

	private HudElementRegistry() {
	}

	@FunctionalInterface
	public interface HudElement {
		void render(GuiGraphics context, DeltaTracker tickCounter);
	}

	/** before null with first: below every other overlay; before null otherwise: above them all. */
	private record Entry(ResourceLocation id, ResourceLocation before, boolean first, HudElement element) {
	}

	private static final List<Entry> ELEMENTS = new ArrayList<>();
	private static final Map<ResourceLocation, Function<HudElement, HudElement>> REPLACEMENTS = new HashMap<>();

	public static void addFirst(ResourceLocation id, HudElement element) {
		ELEMENTS.add(new Entry(id, null, true, element));
	}

	public static void addLast(ResourceLocation id, HudElement element) {
		ELEMENTS.add(new Entry(id, null, false, element));
	}

	public static void attachElementBefore(ResourceLocation before, ResourceLocation id, HudElement element) {
		ELEMENTS.add(new Entry(id, before, false, element));
	}

	public static void replaceElement(ResourceLocation id, Function<HudElement, HudElement> replacer) {
		REPLACEMENTS.merge(id, replacer, (a, b) -> original -> b.apply(a.apply(original)));
	}

	public static void register(IEventBus modBus, IEventBus forgeBus) {
		modBus.addListener((RegisterGuiOverlaysEvent e) -> {
			for (Entry entry : ELEMENTS) {
				net.minecraftforge.client.gui.overlay.IGuiOverlay overlay =
						(gui, graphics, partialTick, width, height) -> entry.element().render(graphics, new DeltaTracker(partialTick));
				if (entry.before() == null && entry.first()) {
					e.registerBelowAll(entry.id().getPath(), overlay);
				} else if (entry.before() == null) {
					e.registerAboveAll(entry.id().getPath(), overlay);
				} else {
					e.registerBelow(entry.before(), entry.id().getPath(), overlay);
				}
			}
		});
		forgeBus.addListener(HudElementRegistry::drawWithGuiHidden);
		forgeBus.addListener((RenderGuiOverlayEvent.Pre e) -> {
			NamedGuiOverlay overlay = e.getOverlay();
			Function<HudElement, HudElement> replacer = REPLACEMENTS.get(overlay.id());
			if (replacer == null) {
				return;
			}
			e.setCanceled(true);
			Minecraft client = Minecraft.getInstance();
			int width = e.getWindow().getGuiScaledWidth();
			int height = e.getWindow().getGuiScaledHeight();
			HudElement original = (graphics, tick) -> overlay.overlay().render((ForgeGui) client.gui, graphics,
					tick.getGameTimeDeltaPartialTick(true), width, height);
			replacer.apply(original).render(e.getGuiGraphics(), new DeltaTracker(e.getPartialTick()));
		});
	}

	/** Fabric 1.21.11 draws the sleep fade - and what is attached before it - with the HUD hidden (F1);
	 * 1.20.1 skips the whole GUI then. Those elements (smoke and flash blocking the view) are drawn at
	 * the end of the world's rendering instead, with the GUI's projection, while the HUD is hidden. */
	private static void drawWithGuiHidden(net.minecraftforge.client.event.RenderLevelStageEvent e) {
		Minecraft client = Minecraft.getInstance();
		if (e.getStage() != net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_LEVEL || !client.options.hideGui
				|| client.screen != null) {
			return;
		}
		List<HudElement> elements = new ArrayList<>();
		for (Entry entry : ELEMENTS) {
			if (VanillaHudElements.SLEEP.equals(entry.before())) {
				elements.add(entry.element());
			}
		}
		if (elements.isEmpty()) {
			return;
		}
		com.mojang.blaze3d.platform.Window window = client.getWindow();
		org.joml.Matrix4f projection = new org.joml.Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix());
		com.mojang.blaze3d.vertex.VertexSorting sorting = com.mojang.blaze3d.systems.RenderSystem.getVertexSorting();
		com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(new org.joml.Matrix4f().setOrtho(0f, (float) window.getGuiScaledWidth(),
				(float) window.getGuiScaledHeight(), 0f, 1000f, 3000f), com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
		com.mojang.blaze3d.vertex.PoseStack modelView = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
		modelView.pushPose();
		modelView.setIdentity();
		modelView.translate(0f, 0f, -2000f);
		com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
		com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
		GuiGraphics graphics = new GuiGraphics(client, client.renderBuffers().bufferSource());
		DeltaTracker tick = new DeltaTracker(e.getPartialTick());
		for (HudElement element : elements) {
			element.render(graphics, tick);
		}
		graphics.flush();
		modelView.popPose();
		com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
		com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(projection, sorting);
	}
}
