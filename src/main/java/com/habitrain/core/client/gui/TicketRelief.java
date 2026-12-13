package com.habitrain.core.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

final class TicketRelief {
    private TicketRelief() {}

    static void tilt(GuiGraphics graphics, TicketUiGeometry.Tilt tilt) {
        if (tilt.yaw() == 0 && tilt.pitch() == 0) return;
        graphics.pose().last().pose().scale(1, 1, 0.001f).rotateY(tilt.yaw()).rotateX(tilt.pitch());
    }

    static void light(GuiGraphics graphics, GuiGeo mesh, TicketArt.Shape shape, TicketArt.Part part) {
        var pose = graphics.pose().last().pose();
        float incidence = -0.56f * pose.m20() - 0.74f * pose.m21();
        if (Math.abs(incidence) < 0.015f) return;
        int tint = incidence > 0 ? 0xFFFFDB9C : 0xFF091431;
        int near = RailArt.a(tint, Math.abs(incidence) * 0.34f);
        int far = RailArt.a(tint, Math.abs(incidence) * 0.09f);
        TicketArt.stock(mesh, shape, part, near, far);
    }

    static void surface(GuiGeo mesh, TicketArt.Shape shape, TicketArt.Part part, boolean ivory) {
        float seam = shape.stubX();
        float radius = shape.notch();
        float height = shape.h();
        float corner = shape.corner();
        int shade = ivory ? 0x46714822 : 0x88030B22;
        int highlight = ivory ? 0xBAFFFDE6 : 0x2C88A8CC;
        if (part != TicketArt.Part.STUB) {
            bevel(mesh, corner, seam - radius, height, shade, highlight);
            mesh.rectH(seam - radius, radius, seam, height - radius, shade & 0xFFFFFF, shade);
            mesh.rectH(0, corner, 3, height - corner, highlight, highlight & 0xFFFFFF);
        }
        if (part != TicketArt.Part.BODY) {
            bevel(mesh, seam + radius, shape.w() - corner, height, shade, highlight);
            mesh.rectH(seam, radius, seam + radius, height - radius, highlight, highlight & 0xFFFFFF);
            mesh.rectH(shape.w() - 4, corner, shape.w(), height - corner, shade & 0xFFFFFF, shade);
        }
        if (part == TicketArt.Part.WHOLE) {
            for (float pos = radius + 2; pos < height - radius - 2; pos += 4) {
                mesh.rect(seam - 0.7f, pos, seam + 0.65f, pos + 2, 0xC8050B1C);
                mesh.rect(seam - 0.7f, pos + 2, seam + 0.65f, pos + 2.6f, highlight);
            }
        }
    }

    private static void bevel(GuiGeo mesh, float left, float right, float height, int shade, int highlight) {
        mesh.rectV(left, 0, right, 2, 0x90FFEEBF, 0x00FFEEBF);
        mesh.rectV(left, height - 5, right, height, shade & 0xFFFFFF, shade);
        mesh.rectV(left, height, right, height + 1.9f, 0xFFAA8148, 0xFF39251E);
        mesh.rectH(left, height, right, height + 0.5f, highlight, 0x66EDB85A);
    }

    static void compass(GuiGeo mesh, float centerX, float centerY, float radius, float progress) {
        compass(mesh, centerX, centerY, radius, progress, 1.0f);
    }

    static void compass(GuiGeo mesh, float centerX, float centerY, float radius, float progress, float alpha) {
        float a = Mth.clamp(alpha, 0.0f, 1.0f);
        if (a <= 0.01f || radius <= 1.2f) {
            return;
        }
        mesh.disc(centerX + radius * 0.1f, centerY + radius * 0.15f, radius * 1.24f, radius * 1.22f,
                TicketArt.fade(0xAD341B07, a), 0x00341B07);
        mesh.disc(centerX, centerY + 1.4f * a, radius, TicketArt.fade(0xFF6B421F, a));
        mesh.ring(centerX, centerY, radius * 0.79f, radius, 1,
                TicketArt.fade(0xFF9A5C22, a), TicketArt.fade(0xFFFFE296, a));
        mesh.arc(centerX, centerY, radius * 0.90f, radius, 1, 0, Mth.PI,
                TicketArt.fade(0xFFF5C168, a), TicketArt.fade(0xFF8C551E, a));
        mesh.disc(centerX, centerY, radius * 0.84f, radius * 0.84f,
                TicketArt.fade(0xFF325279, a), TicketArt.fade(0xFF0B1631, a));
        mesh.ring(centerX, centerY, radius * 0.53f, radius * 0.56f, TicketArt.fade(0x817798B9, a));
        for (int tick = 0; tick < 32; tick++) {
            float angle = tick * Mth.TWO_PI / 32;
            float outerX = Mth.cos(angle) * radius;
            float outerY = Mth.sin(angle) * radius;
            float length = tick % 4 == 0 ? 0.6f : 0.72f;
            mesh.line(centerX + outerX * length, centerY + outerY * length,
                    centerX + outerX * 0.8f, centerY + outerY * 0.8f, 0.65f, TicketArt.fade(RailArt.BRASS_LIGHT, a));
        }
        for (int spoke = 0; spoke < 8; spoke++) {
            float angle = spoke * Mth.PI / 4 + progress * Mth.TWO_PI;
            float reach = radius * (spoke % 2 == 0 ? 0.74f : 0.44f);
            float tipX = centerX + Mth.cos(angle) * reach;
            float tipY = centerY + Mth.sin(angle) * reach;
            float offsetX = Mth.sin(angle) * radius * 0.14f;
            float offsetY = -Mth.cos(angle) * radius * 0.14f;
            int tip = TicketArt.fade(spoke == 6 ? 0xFFFF5547 : RailArt.BRASS_LIGHT, a);
            mesh.tri(centerX, centerY, TicketArt.fade(RailArt.BRASS, a), tipX, tipY, tip,
                    centerX + offsetX, centerY + offsetY, TicketArt.fade(RailArt.CHAMPAGNE, a));
            mesh.tri(centerX, centerY, TicketArt.fade(0xFF5B2F11, a), tipX, tipY, tip,
                    centerX - offsetX, centerY - offsetY, TicketArt.fade(0xFFAE632B, a));
        }
        mesh.disc(centerX, centerY, radius * 0.12f, TicketArt.fade(0xFF78431D, a));
        mesh.disc(centerX - 0.4f, centerY - 0.4f, radius * 0.08f, TicketArt.fade(RailArt.CHAMPAGNE, a));
    }

    static void brassCorners(GuiGeo mesh, TicketArt.Shape shape, TicketArt.Part part, float light, float alpha) {
        float corner = shape.corner();
        for (int side = 0; side < 2; side++) {
            if (side == 0 && part == TicketArt.Part.STUB || side == 1 && part == TicketArt.Part.BODY) continue;
            float originX = side * shape.w();
            float inward = side == 0 ? 1 : -1;
            for (int row = 0; row < 2; row++) {
                float originY = row * shape.h();
                float down = row == 0 ? 1 : -1;
                float glint = Mth.clamp(0.58f - 0.32f * row - inward * light * 0.42f, 0, 1);
                int shadow = RailArt.a(0xFF2C190E, alpha * 0.9f);
                int bronze = RailArt.a(0xFF975C27, alpha);
                int gold = RailArt.a(GuiGeo.lerpColor(0xFFCA9141, 0xFFFFF2B0, glint), alpha);
                int shine = RailArt.a(0xFFFFF8DE, alpha * (0.35f + 0.65f * glint));
                float tip = corner + 4;
                mesh.quad(originX, originY + down * corner, bronze, originX, originY + down * tip, shadow,
                        originX + inward * tip, originY, bronze, originX + inward * corner, originY, gold);
                mesh.line(originX, originY + down * (corner + 1), originX + inward * (corner + 1), originY,
                        1.25f, gold, shine);
                mesh.line(originX, originY + down * tip, originX + inward * tip, originY, 0.8f, shadow);
                float pinX = originX + inward * (corner + 2) * 0.5f;
                float pinY = originY + down * (corner + 2) * 0.5f;
                mesh.disc(pinX, pinY, 1.05f, shadow);
                mesh.disc(pinX - 0.25f, pinY - 0.25f, 0.7f, shine);
            }
        }
    }
}
