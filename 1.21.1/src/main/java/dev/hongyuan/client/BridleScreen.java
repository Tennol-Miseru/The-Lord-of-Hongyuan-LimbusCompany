package dev.hongyuan.client;

import dev.hongyuan.Beast;
import dev.hongyuan.Regalia;
import dev.hongyuan.Signal;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.time.Duration;
import java.util.EnumMap;

/** A live view of the server roster. Only the name buttons change the next call. */
final class BridleScreen extends Screen {
    private static final Identifier CHEST = Identifier.of("minecraft", "textures/gui/container/generic_54.png");
    private static final int EDGE = 6, PADDING = 8, ROW_STEP = 22;
    private static final int PANEL_HEIGHT = 50 + ROW_STEP * Beast.ROSTER.size();
    private static final int INK = 0x404040, INACTIVE = 0x606060;
    private static final String KEY = "screen.hongyuan.bridle.";
    private static final Text FALLEN = Text.translatable(KEY + "fallen");
    private static final Text NEXT = Text.translatable(KEY + "next");
    private static final Text DEPLOYED = Text.translatable(KEY + "deployed");

    private final EnumMap<Beast, ButtonWidget> rows = new EnumMap<>(Beast.class);
    private final Text[] values = new Text[Beast.ALL.length];
    private final Text[] states = new Text[Beast.ALL.length];
    private Signal.Roster data;
    private ButtonWidget recall;
    private int x, y, panelWidth, refresh;

    private BridleScreen(Signal.Roster state) {
        super(Text.translatable("item.hongyuan.bridle"));
        data = state;
    }

    static void receive(Signal.Roster pkt) {
        var mc = MinecraftClient.getInstance();
        if (mc.player == null || !mc.player.isAlive() || pkt.state().length != Beast.ALL.length) return;
        if (mc.currentScreen instanceof BridleScreen screen) {
            screen.data = pkt;
            screen.apply();
        } else if (pkt.open() && (mc.currentScreen == null || mc.currentScreen instanceof HandledScreen<?>)) {
            if (mc.currentScreen instanceof HandledScreen<?>) mc.player.closeHandledScreen();
            mc.setScreen(new BridleScreen(pkt));
        }
    }

    private static void send(int action) {
        if (ClientPlayNetworking.canSend(Signal.Input.ID)) ClientPlayNetworking.send(new Signal.Input(action));
    }

    @Override
    protected void init() {
        rows.clear();
        int nameWidth = 36;
        for (var beast : Beast.ROSTER) {
            nameWidth = Math.max(nameWidth, textRenderer.getWidth(Text.translatable(KEY + beast.key())) + 8);
        }
        panelWidth = nameWidth + 116;
        x = (width - panelWidth) / 2;
        y = (height - PANEL_HEIGHT) / 2;

        // The panel is the first drawable, below the vanilla buttons but above the world blur.
        addDrawable((context, mouseX, mouseY, delta) -> drawPanel(context));
        int top = y + 18;
        for (var beast : Beast.ROSTER) {
            ButtonWidget button = ButtonWidget.builder(Text.translatable(KEY + beast.key()),
                            unused -> send(Signal.Input.CHOOSE - beast.ordinal()))
                    .dimensions(x + PADDING, top, nameWidth, 20)
                    .tooltip(Tooltip.of(Text.literal(beast.art)))
                    .build();
            button.setTooltipDelay(Duration.ofMillis(600));
            rows.put(beast, addDrawableChild(button));
            top += ROW_STEP;
        }
        recall = addDrawableChild(ButtonWidget.builder(Text.translatable(KEY + "recall"),
                        unused -> send(Signal.Input.RECALL_MENU))
                .dimensions(x + PADDING, y + PANEL_HEIGHT - 28, panelWidth - 2 * PADDING, 20).build());
        apply();
    }

    private void apply() {
        rows.forEach((beast, button) -> {
            int i = beast.ordinal();
            // Positive values are HP. Negative values are seconds remaining until resummon.
            int hp = data.state()[i];
            button.active = hp > 0;
            values[i] = button.active ? Text.literal(hp + "/" + Beast.MAX_HEALTH)
                                      : Text.translatable(KEY + "seconds", -hp);
            if (!button.active) states[i] = FALLEN;
            else if (data.selected() == i) states[i] = NEXT;
            else if ((data.deployed() & (1 << i)) != 0) states[i] = DEPLOYED;
            else states[i] = null;
        });
        if (recall != null) recall.active = data.deployed() != 0;
    }

    @Override
    public void tick() {
        if (client.player == null || !client.player.isAlive() || client.player.isSpectator()
                || !Regalia.combined(client.player)) {
            close();
            return;
        }
        if (++refresh >= 10) {
            refresh = 0;
            send(Signal.Input.REFRESH);
        }
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (client.options.inventoryKey.matchesKey(key, scan)) {
            close();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private void drawPanel(DrawContext context) {
        drawFrame(context);
        context.drawText(textRenderer, title, x + PADDING, y + 6, INK, false);
        int right = x + panelWidth - PADDING;
        for (var beast : Beast.ROSTER) {
            ButtonWidget button = rows.get(beast);
            int i = beast.ordinal(), top = button.getY() + 6;
            int color = button.active ? INK : INACTIVE;
            centered(context, values[i], right - 67, top, color);
            if (states[i] != null) centered(context, states[i], right - 21, top, color);
        }
    }

    private void centered(DrawContext context, Text label, int center, int top, int color) {
        context.drawText(textRenderer, label, center - textRenderer.getWidth(label) / 2, top, color, false);
    }

    // Use the chest's original 176 x 222 frame and a blank bit of its title area, never the slots.
    private static final int[] U = {0, 10, 176 - EDGE}, V = {0, 9, 222 - EDGE};

    private void drawFrame(DrawContext context) {
        int left = x;
        for (int col = 0; col < 3; col++) {
            int w = col == 1 ? panelWidth - 2 * EDGE : EDGE;
            int top = y;
            for (int row = 0; row < 3; row++) {
                int h = row == 1 ? PANEL_HEIGHT - 2 * EDGE : EDGE;
                context.drawTexture(CHEST, left, top, w, h, U[col], V[row],
                        col == 1 ? 1 : EDGE, row == 1 ? 1 : EDGE, 256, 256);
                top += h;
            }
            left += w;
        }
    }
}
