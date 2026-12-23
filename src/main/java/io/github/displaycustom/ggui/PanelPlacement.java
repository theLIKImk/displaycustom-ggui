package io.github.displaycustom.ggui;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.util.Vector;

final class PanelPlacement {
    private static final double GAP = .035;
    private static final int[][] OFFSETS = {
        {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}
    };

    private PanelPlacement() {}

    record ScreenBox(double left, double right, double bottom, double top) {
        boolean overlaps(ScreenBox other) {
            return left < other.right + GAP && right + GAP > other.left
                && bottom < other.top + GAP && top + GAP > other.bottom;
        }
    }

    static Location find(Location eye, Form form, Iterable<Panel> open) {
        var occupied = new ArrayList<ScreenBox>();
        boolean hasPanels = false;
        for (Panel panel : open) {
            hasPanels = true;
            ScreenBox screen = panel.screenBox(eye);
            if (screen != null) occupied.add(screen);
        }
        var axes = Panel.Axes.at(eye);
        Location front = eye.clone().add(axes.front().clone().multiply(form.distance()));
        Location center = candidate(eye, front, form, occupied);
        if (center != null || !hasPanels) return center;
        for (double scale : new double[]{.70, .96, 1.24, 1.55, 2.0}) {
            for (int[] offset : OFFSETS) {
                Location side = front.clone()
                    .add(axes.right().clone().multiply(-offset[0] * scale * form.width()))
                    .add(axes.up().clone().multiply(offset[1] * scale * form.height()));
                center = candidate(eye, side, form, occupied);
                if (center != null) return center;
            }
        }
        return null;
    }

    private static Location candidate(Location eye, Location location, Form form, List<ScreenBox> occupied) {
        Vector toPanel = location.toVector().subtract(eye.toVector());
        double distance = toPanel.length();
        if (distance >= Panel.REACH - .05 || !location.isChunkLoaded()) return null;
        Location center = location.setDirection(toPanel.clone().multiply(-1));
        ScreenBox screen = project(eye, center, form.width() + .25, form.height());
        if (screen == null || occupied.stream().anyMatch(screen::overlaps)) return null;
        if (eye.getWorld().rayTraceBlocks(eye, toPanel.normalize(), distance + .05, FluidCollisionMode.NEVER, true) != null) {
            return null;
        }
        return center;
    }

    static ScreenBox project(Location eye, Location center, double width, double height) {
        if (!java.util.Objects.equals(eye.getWorld(), center.getWorld())) return null;
        var camera = Panel.Axes.at(eye);
        var panel = Panel.Axes.at(center);
        Vector relative = center.toVector().subtract(eye.toVector());
        double left = Double.POSITIVE_INFINITY;
        double right = Double.NEGATIVE_INFINITY;
        double bottom = Double.POSITIVE_INFINITY;
        double top = Double.NEGATIVE_INFINITY;
        boolean visible = false;
        for (int x : new int[]{-1, 1}) {
            for (int y : new int[]{-1, 1}) {
                Vector corner = relative.clone().add(panel.right().clone().multiply(x * width / 2))
                    .add(panel.up().clone().multiply(y * height / 2));
                double depth = corner.dot(camera.front());
                visible |= depth > .12;
                double sx = corner.dot(camera.right()) / Math.max(.12, depth);
                double sy = corner.dot(camera.up()) / Math.max(.12, depth);
                left = Math.min(left, sx);
                right = Math.max(right, sx);
                bottom = Math.min(bottom, sy);
                top = Math.max(top, sy);
            }
        }
        return visible ? new ScreenBox(left, right, bottom, top) : null;
    }
}
