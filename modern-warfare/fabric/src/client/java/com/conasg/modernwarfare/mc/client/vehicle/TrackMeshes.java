package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.TrackPath;
import com.conasg.modernwarfare.core.vehicle.TrackSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.List;

/** The sprockets and idlers at both ends, and every link of both tracks. */
final class TrackMeshes {

    private final VehicleSpec spec;
    private final TrackSpec tracks;
    private final RenderType paint;
    private final ObjEntityMesh sprocket;
    private final ObjEntityMesh idler;
    private final ObjEntityMesh link;

    TrackMeshes(ResourceManager resources, VehicleSpec spec, TrackSpec tracks, RenderType paint) {
        this.spec = spec;
        this.tracks = tracks;
        this.paint = paint;
        sprocket = VehicleMeshes.load(resources, spec.id() + "_roller_front");
        idler = VehicleMeshes.load(resources, spec.id() + "_roller_rear");
        link = VehicleMeshes.load(resources, spec.id() + "_link");
    }

    /**
     * @param side    1 for the left, -1 for the right
     * @param rolled  how far this track has run
     * @param pressed how far each road wheel is pressed in
     * @param thrown  whether the track has come off, which leaves only the wheels
     */
    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, int side, double rolled, float[] pressed,
                boolean thrown) {
        submitRoller(poseStack, collector, light, side, tracks.rollers().getFirst(), sprocket, thrown ? 0 : rolled);
        submitRoller(poseStack, collector, light, side, tracks.rollers().getLast(), idler, thrown ? 0 : rolled);
        if (thrown || link.isEmpty()) {
            return;
        }
        double[] springs = new double[pressed.length];
        for (int i = 0; i < springs.length; i++) {
            springs[i] = pressed[i];
        }
        List<TrackPath.Link> links = new TrackPath(spec, tracks, side, springs).links(tracks.links(), rolled);
        float x = (float) (side * tracks.apart());
        collector.submitCustomGeometry(poseStack, paint, (pose, vc) -> {
            for (TrackPath.Link at : links) {
                PoseStack.Pose here = pose.copy();
                here.translate(x, (float) at.y(), (float) at.z());
                here.rotate(Axis.XP.rotation((float) -at.angle()));
                link.render(here, vc, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            }
        });
    }

    private void submitRoller(PoseStack poseStack, SubmitNodeCollector collector, int light, int side,
                              TrackSpec.Roller roller, ObjEntityMesh mesh, double rolled) {
        poseStack.pushPose();
        poseStack.translate(side * tracks.apart(), roller.y(), roller.z());
        float spin = (float) (rolled / (roller.radius() + tracks.shoe() / 2) % (Math.PI * 2));
        if (side < 0) {
            poseStack.rotate(Axis.YP.rotationDegrees(180.0f));
            spin = -spin;
        }
        poseStack.rotate(Axis.XP.rotation(spin));
        mesh.submit(poseStack, collector, paint, light);
        poseStack.popPose();
    }
}
