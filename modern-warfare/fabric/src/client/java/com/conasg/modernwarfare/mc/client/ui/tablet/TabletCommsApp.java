package com.conasg.modernwarfare.mc.client.ui.tablet;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.core.comms.RadioChannel;
import com.conasg.modernwarfare.mc.client.ClientRadioInbox;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.comms.TacticalRadioItem;
import com.conasg.modernwarfare.mc.map.MapOverlayPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import java.util.List;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Live Comms Mesh &amp; Hardware Telemetry app inside the EUD Tablet: RF link SNR gauge, jamming
 * alerts, team relay nodes, buffered offline recon tiles, equipped gear, and recent VHF SMS log.
 */
public final class TabletCommsApp implements TabletApp {

    @Override
    public String id() {
        return "net";
    }

    @Override
    public String label() {
        return "NET";
    }

    @Override
    public int accentColor() {
        return AMBER;
    }

    @Override
    public String tabTooltip() {
        return "Comms Mesh & Datalink Telemetry\nView RF SNR, relays, recon buffer & SMS log";
    }

    @Override
    public void render(CrtCanvas c, int x, int y, int w, int h, Context ctx) {
        int px = x + 8;
        int py = y + 6;
        int pw = w - 16;
        MapOverlayPayload ov = ctx.overlay();

        // Top RF Link Telemetry Card
        int topH = 66;
        c.fillRect(px, py, pw, topH, BG_PANEL);
        c.drawRect(px, py, pw, topH, BORDER_DIM);
        c.drawText(px + 8, py + 6, "TACTICAL DATALINK & RF MESH", GREEN, 1);

        int sig = ov != null ? ov.selfSignalPercent() : 0;
        boolean jam = ov != null && ov.selfJamDominated();
        int buf = ov != null ? ov.selfBufferedTiles() : 0;
        int sigCol = jam ? RED : sig >= 45 ? GREEN : sig >= 8 ? AMBER : RED;

        String linkStatus = jam ? ("ELECTRONIC JAMMING DETECTED (" + sig + "%)")
                : sig >= 45 ? ("STRONG RELAY UPLINK (" + sig + "%)")
                : sig >= 8 ? ("WEAK / FRINGE UPLINK (" + sig + "%)")
                : "NO UPLINK - LOCAL CACHE ONLY";
        c.drawText(px + 8, py + 19, linkStatus, sigCol, 1);

        // Horizontal SNR bar
        int barW = pw - 16;
        c.fillRect(px + 8, py + 31, barW, 8, BG_DARK);
        c.drawRect(px + 8, py + 31, barW, 8, BORDER_DIM);
        int fillW = (int) Math.round((barW - 2) * Math.max(0, Math.min(100, sig)) / 100.0);
        if (fillW > 0) {
            c.fillRect(px + 9, py + 32, fillW, 6, sigCol);
        }

        // Buffered recon tiles status
        if (buf > 0) {
            c.drawText(px + 8, py + 46,
                    "BUFFERED RECON TILES: " + buf + "  (RETURN TO RELAY RANGE - LOST ON DEATH)",
                    AMBER, 1);
        } else {
            c.drawText(px + 8, py + 46,
                    "RECON SYNC: UP TO DATE  |  ALL SURVEYED TILES UPLOADED",
                    GREEN_MID, 1);
        }

        py += topH + 8;
        int splitH = Math.max(80, h - topH - 22);
        int leftW = (pw - 6) / 2;
        int rightX = px + leftW + 6;
        int rightW = pw - leftW - 6;

        // Left: Equipped Hardware + Active Relays
        c.fillRect(px, py, leftW, splitH, BG_PANEL);
        c.drawRect(px, py, leftW, splitH, BORDER_DIM);
        c.drawText(px + 8, py + 6, "EQUIPPED COMMS & RELAYS", CYAN, 1);

        Minecraft mc = Minecraft.getInstance();
        ItemStack comms = mc.player != null ? CommsSlotContainer.getCommsItem(mc.player) : ItemStack.EMPTY;
        int ly = py + 19;
        if (comms.getItem() instanceof TacticalRadioItem) {
            RadioChannel ch = TacticalRadioItem.channelOf(comms);
            c.drawText(px + 8, ly, "COMMS: PRC-152 RADIO", GREEN, 1);
            ly += 10;
            c.drawText(px + 8, ly,
                    ch.poweredOn()
                            ? ("CH " + ch.activeChannel() + " · " + ch.frequencyMhz() + " MHZ · VOL " + ch.volumePercent() + "%")
                            : "POWERED OFF (IFF DARK)",
                    ch.poweredOn() ? WHITE : RED, 1);
        } else if (!comms.isEmpty()) {
            c.drawText(px + 8, ly, "COMMS: IFF TRANSPONDER", GREEN, 1);
            ly += 10;
            c.drawText(px + 8, ly, "MAP + IFF SQUAWK ACTIVE", WHITE, 1);
        } else {
            c.drawText(px + 8, ly, "COMMS SLOT: EMPTY (DARK)", RED, 1);
            ly += 10;
            c.drawText(px + 8, ly, "EQUIP RADIO OR TRANSPONDER", MUTED, 1);
        }

        ly += 15;
        c.drawHLine(px + 6, ly - 3, leftW - 12, BORDER_DIM);
        int relays = ov != null ? ov.relays().size() : 0;
        int players = ov != null ? ov.players().size() : 0;
        c.drawText(px + 8, ly + 2, "TEAM RELAY NODES: " + relays, CYAN, 1);
        ly += 11;
        c.drawText(px + 8, ly + 2, "IFF CONTACTS TRACKED: " + players, GREEN_MID, 1);
        ly += 13;
        if (ov != null) {
            int shown = 0;
            for (var r : ov.relays()) {
                if (ly + 10 > py + splitH - 4 || shown++ >= 5) {
                    break;
                }
                c.drawText(px + 8, ly,
                        "RLY " + r.x() + "," + r.z() + "  R=" + r.rangeBlocks() + "m"
                                + (r.batteryPercent() >= 0 ? (" " + r.batteryPercent() + "%") : ""),
                        r.operational() ? MUTED : RED, 1);
                ly += 9;
            }
        }

        // Right: Recent Radio SMS Log
        c.fillRect(rightX, py, rightW, splitH, BG_PANEL);
        c.drawRect(rightX, py, rightW, splitH, BORDER_DIM);
        c.drawText(rightX + 8, py + 6, "RECENT VHF TRAFFIC", CYAN, 1);

        List<ClientRadioInbox.Entry> recent = ClientRadioInbox.recent(Math.max(4, (splitH - 22) / 11));
        int my = py + 19;
        if (recent.isEmpty()) {
            c.drawText(rightX + 8, my + 6, "(NO RADIO MESSAGES YET)", MUTED, 1);
            c.drawText(rightX + 8, my + 18, "USE RADIO PANE OR /r <MSG>", MUTED, 1);
        } else {
            for (ClientRadioInbox.Entry e : recent) {
                if (my + 10 > py + splitH - 4) {
                    break;
                }
                String line = "CH" + e.channel() + " " + (e.outgoing() ? ">" : e.sender()) + ": " + e.text();
                int col = e.outgoing() ? GREEN : e.jammed() ? RED : e.signalPercent() >= 55 ? CYAN : AMBER;
                c.drawText(rightX + 8, my, CrtPixelFont.truncate(line, rightW - 14, 1), col, 1);
                my += 11;
            }
        }
    }

    @Override
    public boolean handleHit(String hitId, double exactCanvasX, double exactCanvasY, Context ctx) {
        return false;
    }
}
