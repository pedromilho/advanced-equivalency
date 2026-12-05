package br.pedro.aee;

import com.hypixel.hytale.server.core.ui.Anchor;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;

/** The native scroll container owns clipping and wheel input, including on dedicated servers. */
final class BackpackScroll {
    static final String CANVAS = "#BackpackCanvas";
    private static final int COLUMNS = 9;
    private static final int PITCH = 44;
    private static final int SPACING = 4;

    private BackpackScroll() {}

    static void mount(UICommandBuilder ui, InventoryGestures.Section backpack) {
        if (backpack == null) return;
        ui.append("#BackpackHost", "AdvancedEquivalency/BackpackScroll.ui");
        var anchor = new Anchor();
        anchor.setWidth(Value.of(COLUMNS * PITCH - SPACING));
        anchor.setHeight(Value.of(Math.ceilDiv(backpack.capacity(), COLUMNS) * PITCH - SPACING));
        ui.setObject(CANVAS + ".Anchor", anchor);
    }
}
