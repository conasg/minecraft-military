package com.conasg.modernwarfare.mc.client.ui;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernwarfare.core.comms.MultiTapKeypad;
import com.conasg.modernwarfare.core.comms.RadioChannel;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.core.ui.TacticalRadioView;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.ClientRadioInbox;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.map.ClientMapStore;
import com.conasg.modernwarfare.mc.comms.RadioControlPayload;
import com.conasg.modernwarfare.mc.comms.TacticalRadioItem;
import com.conasg.modernwarfare.mc.map.MapOverlayPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Reusable digital military handheld VHF radio pane (PRC-152 class) rendered via the shared
 * pure-Java {@link TacticalRadioView} onto a crisp scaled {@link CrtCanvas} texture — identical in
 * appearance to the standalone desktop UX sandbox.
 */
public final class TacticalRadioPane implements TacticalPane {

    private final MultiTapKeypad composer = new MultiTapKeypad(96);
    private boolean msgMode;
    private boolean localPttHeld;
    private long lastSeenMsgMs;

    private DynamicTexture texture;
    private Identifier textureId;
    private CrtCanvas canvas;

    private int dispX, dispY, dispW, dispH;
    @Nullable
    private String hoveredId;
    @Nullable
    private String pressedId;
    @Nullable
    private Runnable latestHeaderAction;
    @Nullable
    private Runnable latestCloseRequest;
    @Nullable
    private TacticalRadioView.State lastRenderedState;
    private long lastUploadMs = 0L;

    @Override
    public String label() {
        return "RADIO";
    }

    @Override
    public void init() {
        clearUnreadAlert();
        if (texture == null) {
            NativeImage img = new NativeImage(TacticalRadioView.CANVAS_W, TacticalRadioView.CANVAS_H, false);
            texture = new DynamicTexture(() -> "mw_tactical_radio_pane", img);
            textureId = ModernWarfare.id("dynamic/tactical_radio_pane");
            Minecraft.getInstance().getTextureManager().register(textureId, texture);
            canvas = new CrtCanvas(img);
            lastRenderedState = null;
            lastUploadMs = 0L;
        }
    }

    @Override
    public void dispose() {
        if (localPttHeld) {
            localPttHeld = false;
            sendControl(RadioControlPayload.ACTION_PTT_STOP, 0);
        }
        pressedId = null;
        lastRenderedState = null;
        if (texture != null) {
            if (textureId != null) {
                Minecraft.getInstance().getTextureManager().release(textureId);
            }
            texture.close();
            texture = null;
            canvas = null;
        }
    }

    private RadioChannel currentChannel() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return RadioChannel.DEFAULT;
        }
        ItemStack radio = TacticalRadioItem.findAccessibleRadio(mc.player);
        return radio.isEmpty() ? RadioChannel.DEFAULT : TacticalRadioItem.channelOf(radio);
    }

    private boolean isScrambled() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && DimensionInterference.isScrambled(mc.level);
    }

    private boolean hasRadio() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && !TacticalRadioItem.findAccessibleRadio(mc.player).isEmpty();
    }

    private int toCanvasX(double mouseX) {
        return dispW <= 0 ? -1 : (int) Math.floor(((mouseX - dispX) / dispW) * TacticalRadioView.CANVAS_W);
    }

    private int toCanvasY(double mouseY) {
        return dispH <= 0 ? -1 : (int) Math.floor(((mouseY - dispY) / dispH) * TacticalRadioView.CANVAS_H);
    }

    @Override
    public void render(GuiGraphicsExtractor g, Font font,
                       int x, int y, int w, int h,
                       int mouseX, int mouseY, float partialTick,
                       boolean focused,
                       String headerActionLabel,
                       Runnable onHeaderAction,
                       Runnable onCloseRequest) {
        if (canvas == null || texture == null) {
            init();
        }
        clearUnreadAlert();
        this.latestHeaderAction = onHeaderAction;
        this.latestCloseRequest = onCloseRequest;

        // Fill allocated pane cleanly while preserving exact aspect ratio so split-mode height aligns flush with Tablet
        double scale = Math.min((double) w / TacticalRadioView.CANVAS_W, (double) h / TacticalRadioView.CANVAS_H);
        dispW = Math.max(64, (int) Math.round(TacticalRadioView.CANVAS_W * scale));
        dispH = Math.max(100, (int) Math.round(TacticalRadioView.CANVAS_H * scale));
        dispX = x + (w - dispW) / 2;
        dispY = y + (h - dispH) / 2;

        int cx = toCanvasX(mouseX);
        int cy = toCanvasY(mouseY);
        hoveredId = (cx >= 0 && cx < TacticalRadioView.CANVAS_W && cy >= 0 && cy < TacticalRadioView.CANVAS_H)
                ? canvas.hitTest(cx, cy) : null;

        Minecraft mc = Minecraft.getInstance();
        boolean scrambled = isScrambled();
        if (scrambled) {
            msgMode = false;
            if (localPttHeld) {
                localPttHeld = false;
                sendControl(RadioControlPayload.ACTION_PTT_STOP, 0);
            }
        }
        String teamId = ClientTeamState.teamId();
        String dimId = mc.level != null ? mc.level.dimension().identifier().toString() : "minecraft:overworld";
        MapOverlayPayload ov = ClientMapStore.overlay(teamId, dimId);
        int sig = scrambled ? 0 : (ov != null ? ov.selfSignalPercent() : 0);
        boolean jam = scrambled || (ov != null && ov.selfJamDominated());

        TeamRecord team = ClientTeamState.team();
        String callsign = (team != null && !team.solo()) ? team.callsign() : null;

        List<TacticalRadioView.SmsEntry> smsList = List.of();
        if (!scrambled && msgMode) {
            List<ClientRadioInbox.Entry> recent = ClientRadioInbox.recent(5);
            smsList = new ArrayList<>(recent.size());
            for (ClientRadioInbox.Entry e : recent) {
                smsList.add(new TacticalRadioView.SmsEntry(
                        e.sender(), e.text(), e.outgoing(), e.signalPercent(), e.jammed()));
            }
        }

        boolean blink = ((System.currentTimeMillis() / 420L) & 1L) == 0L;
        TacticalRadioView.State st = new TacticalRadioView.State(
                hasRadio(),
                currentChannel(),
                callsign,
                sig,
                jam,
                localPttHeld,
                msgMode,
                composer.text(),
                composer.uppercase(),
                smsList,
                focused,
                blink,
                onHeaderAction != null ? headerActionLabel : null,
                onCloseRequest != null,
                hoveredId,
                pressedId,
                scrambled
        );

        long now = System.currentTimeMillis();
        boolean staticAnimDue = scrambled && (now - lastUploadMs >= 66L);
        if (lastRenderedState == null || !st.equals(lastRenderedState) || staticAnimDue) {
            lastRenderedState = st;
            lastUploadMs = now;
            TacticalRadioView.render(canvas, st);
            canvas.flushToImage();
            texture.upload();
        }

        g.blit(RenderPipelines.GUI_TEXTURED, textureId,
                dispX, dispY, 0f, 0f, dispW, dispH,
                TacticalRadioView.CANVAS_W, TacticalRadioView.CANVAS_H,
                TacticalRadioView.CANVAS_W, TacticalRadioView.CANVAS_H);
    }

    private void onNumericKey(int digit) {
        if (!currentChannel().poweredOn()) {
            return;
        }
        if (msgMode) {
            composer.pressDigit(digit, System.currentTimeMillis());
        } else if (digit >= RadioChannel.MIN_CHANNEL && digit <= RadioChannel.MAX_CHANNEL) {
            sendControl(RadioControlPayload.ACTION_SET_CHANNEL, digit);
        }
    }

    private void submitSms() {
        composer.commitPending();
        String msg = composer.text().trim();
        if (msg.isEmpty()) {
            return;
        }
        ClientPlayNetworking.send(new RadioControlPayload(RadioControlPayload.ACTION_SEND_TEXT, 0, msg));
        composer.clear();
        playClick(1.35f);
    }

    private void sendControl(int action, int value) {
        ClientPlayNetworking.send(new RadioControlPayload(action, value, ""));
    }

    private void playClick(float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.playSound(ModernWarfareSounds.CONSOLE_CLICK, 0.25f, pitch);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (canvas == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        int cx = toCanvasX(event.x());
        int cy = toCanvasY(event.y());
        if (cx < 0 || cx >= TacticalRadioView.CANVAS_W || cy < 0 || cy >= TacticalRadioView.CANVAS_H) {
            return false;
        }
        String hit = canvas.hitTest(cx, cy);
        if (hit == null) {
            return TacticalRadioView.containsBody(cx, cy);
        }
        pressedId = hit;

        Runnable closeAction = latestCloseRequest;
        if (TacticalRadioView.ID_CLOSE.equals(hit) && closeAction != null) {
            playClick(1.1f);
            closeAction.run();
            return true;
        }
        Runnable headerAction = latestHeaderAction;
        if (TacticalRadioView.ID_MIN.equals(hit) && headerAction != null) {
            playClick(1.05f);
            headerAction.run();
            return true;
        }
        if (TacticalRadioView.ID_PWR.equals(hit)) {
            sendControl(RadioControlPayload.ACTION_TOGGLE_POWER, 0);
            playClick(1.15f);
            return true;
        }
        if (isScrambled()) {
            playClick(0.55f);
            return true;
        }
        if (TacticalRadioView.ID_PTT.equals(hit)) {
            if (currentChannel().poweredOn()) {
                localPttHeld = true;
                sendControl(RadioControlPayload.ACTION_PTT_START, 0);
                playClick(1.4f);
            }
            return true;
        }
        if (TacticalRadioView.ID_MSG.equals(hit)) {
            if (currentChannel().poweredOn()) {
                msgMode = !msgMode;
                composer.commitPending();
            }
            playClick(1.15f);
            return true;
        }
        if (TacticalRadioView.ID_GRD.equals(hit)) {
            sendControl(RadioControlPayload.ACTION_TOGGLE_GUARD, 0);
            playClick(1.15f);
            return true;
        }
        if (TacticalRadioView.ID_CLR.equals(hit)) {
            if (msgMode) {
                composer.backspace();
            }
            playClick(1.05f);
            return true;
        }
        if (TacticalRadioView.ID_CH_DOWN.equals(hit)) {
            sendControl(RadioControlPayload.ACTION_PREV_CHANNEL, 0);
            playClick(1.1f);
            return true;
        }
        if (TacticalRadioView.ID_CH_UP.equals(hit)) {
            sendControl(RadioControlPayload.ACTION_NEXT_CHANNEL, 0);
            playClick(1.2f);
            return true;
        }
        if (TacticalRadioView.ID_VOL_DOWN.equals(hit)) {
            sendControl(RadioControlPayload.ACTION_ADJUST_VOLUME, -10);
            playClick(1.05f);
            return true;
        }
        if (TacticalRadioView.ID_VOL_UP.equals(hit)) {
            sendControl(RadioControlPayload.ACTION_ADJUST_VOLUME, 10);
            playClick(1.2f);
            return true;
        }
        if (TacticalRadioView.ID_STAR.equals(hit)) {
            if (msgMode) {
                composer.toggleCase();
            } else {
                sendControl(RadioControlPayload.ACTION_TOGGLE_GUARD, 0);
            }
            playClick(1.15f);
            return true;
        }
        if (TacticalRadioView.ID_ZERO.equals(hit)) {
            if (msgMode && currentChannel().poweredOn()) {
                composer.pressDigit(0, System.currentTimeMillis());
            }
            playClick(1.15f);
            return true;
        }
        if (TacticalRadioView.ID_HASH.equals(hit)) {
            if (currentChannel().poweredOn()) {
                if (msgMode) {
                    submitSms();
                } else {
                    msgMode = true;
                    playClick(1.2f);
                }
            }
            return true;
        }
        if (hit.startsWith(TacticalRadioView.PREFIX_CH_PILL)) {
            int targetCh = Integer.parseInt(hit.substring(TacticalRadioView.PREFIX_CH_PILL.length()));
            sendControl(RadioControlPayload.ACTION_SET_CHANNEL, targetCh);
            playClick(1.15f);
            return true;
        }
        if (hit.startsWith(TacticalRadioView.PREFIX_DIGIT)) {
            int digit = Integer.parseInt(hit.substring(TacticalRadioView.PREFIX_DIGIT.length()));
            onNumericKey(digit);
            playClick(1.15f);
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        pressedId = null;
        if (localPttHeld) {
            localPttHeld = false;
            sendControl(RadioControlPayload.ACTION_PTT_STOP, 0);
            playClick(0.85f);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0.0 || isScrambled()) {
            return false;
        }
        int cx = toCanvasX(mouseX);
        int cy = toCanvasY(mouseY);
        if (!msgMode && TacticalRadioView.containsBody(cx, cy)) {
            sendControl(scrollY > 0
                    ? RadioControlPayload.ACTION_NEXT_CHANNEL
                    : RadioControlPayload.ACTION_PREV_CHANNEL, 0);
            playClick(1.1f);
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (isScrambled() || !currentChannel().poweredOn()) {
            return false;
        }
        char ch = (char) event.codepoint();
        if (msgMode) {
            composer.typeChar(ch);
            return true;
        }
        if (ch >= '1' && ch <= '8') {
            sendControl(RadioControlPayload.ACTION_SET_CHANNEL, ch - '0');
            playClick(1.15f);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (msgMode) {
            if (key == InputConstants.KEY_ESCAPE) {
                msgMode = false;
                return true;
            }
            if (key == InputConstants.KEY_BACKSPACE) {
                composer.backspace();
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                submitSms();
                return true;
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean isCapturingTextInput() {
        return msgMode;
    }

    @Override
    @Nullable
    public String hoveredTooltip(int mouseX, int mouseY) {
        if (canvas == null) {
            return null;
        }
        int cx = toCanvasX(mouseX);
        int cy = toCanvasY(mouseY);
        if (cx < 0 || cx >= TacticalRadioView.CANVAS_W || cy < 0 || cy >= TacticalRadioView.CANVAS_H) {
            return null;
        }
        return canvas.tooltipAt(cx, cy);
    }

    @Override
    public boolean hasUnreadAlert() {
        ClientRadioInbox.Entry latest = ClientRadioInbox.latest();
        return latest != null && !latest.outgoing() && latest.receivedAtMs() > lastSeenMsgMs;
    }

    @Override
    public void clearUnreadAlert() {
        ClientRadioInbox.Entry latest = ClientRadioInbox.latest();
        if (latest != null) {
            lastSeenMsgMs = Math.max(lastSeenMsgMs, latest.receivedAtMs());
        }
    }
}
