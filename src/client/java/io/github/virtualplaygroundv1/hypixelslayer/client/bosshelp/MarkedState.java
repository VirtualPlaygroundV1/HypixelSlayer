package io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp;

/** Von EntityRenderStateMixin an jeden Render-Zustand angehängt: Farbe zum Einfärben des Modells (0 = keine). */
public interface MarkedState {
	int hypixelslayer$fillColor();

	void hypixelslayer$setFillColor(int color);
}
