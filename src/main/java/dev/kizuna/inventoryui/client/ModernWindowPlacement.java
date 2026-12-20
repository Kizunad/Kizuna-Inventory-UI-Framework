package dev.kizuna.inventoryui.client;

import static dev.kizuna.inventoryui.client.ModernMetrics.WINDOW_HEADER_HEIGHT;

import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import java.util.LinkedHashSet;
import java.util.List;

/** 新版展开窗的缺省落点，所有坐标均为宿主内的逻辑像素。 */
final class ModernWindowPlacement {
    private static final int GAP = 4;

    private ModernWindowPlacement() {}

    /**
     * 落点不会比 minimumHeight 矮；首选外框本来就更矮时（屏幕放不下最小高），以首选外框为准。
     * controls 是旧窗里要露出来的控件：比旧标题次要，比保住整窗高度重要，为空时落点和没有这一项时相同。
     */
    static Rect place(Rect preferred, int minimumHeight, Rect frame, List<Rect> obstacles, List<Rect> controls) {
        // 窄屏上把第一个窄窗靠边，给下一个窗留下连续空间。
        int width = preferred.width();
        int left = preferred.x();
        if (left < width && width <= frame.width() / 2) {
            left = Math.min(GAP, frame.width() - width);
        }
        Rect origin = new Rect(left, preferred.y(), width, preferred.height());
        if (obstacles.isEmpty()) {
            return origin;
        }
        var xs = new LinkedHashSet<Integer>();
        var ys = new LinkedHashSet<Integer>();
        var blocked = new Blocked(obstacles, controls);
        xs.add(left);
        ys.add(origin.y());
        for (var obstacle : obstacles) {
            // 障碍四边决定所有可用空隙；先试留缝的位置，刚好够宽时允许贴边。
            int right = obstacle.x() + obstacle.width();
            int bottom = obstacle.y() + obstacle.height();
            xs.add(right + GAP);
            xs.add(right);
            xs.add(obstacle.x() - width - GAP);
            xs.add(obstacle.x() - width);
            ys.add(bottom + GAP);
            ys.add(bottom);
            ys.add(obstacle.y() - origin.height());
            ys.add(obstacle.y() + WINDOW_HEADER_HEIGHT);
        }
        for (var control : controls) {
            xs.add(control.x() + control.width() + GAP);
            xs.add(control.x() - width - GAP);
            ys.add(control.y() + control.height() + GAP);
            ys.add(control.y() - origin.height() - GAP);
        }
        return closest(origin, minimumHeight, frame, blocked, xs, ys);
    }

    private static Rect closest(Rect origin, int minimumHeight, Rect frame, Blocked blocked,
                                Iterable<Integer> xs, Iterable<Integer> ys) {
        int shortest = Math.max(WINDOW_HEADER_HEIGHT, minimumHeight);
        Rect best = origin;
        Score score = score(origin, origin, blocked);
        int right = frame.width() - origin.width();
        int bottom = frame.y() + frame.height();
        for (int x : xs) {
            int left = Math.clamp(x, 0, right);
            for (int y : ys) {
                int top = Math.clamp(y, frame.y(), bottom - origin.height());
                Rect full = new Rect(left, top, origin.width(), origin.height());
                Score candidate = score(full, origin, blocked);
                if (candidate.betterThan(score)) {
                    best = full;
                    score = candidate;
                }
                // 整窗放不下且会挡标题时，可在旧标题下缩短正文，保留两个拖动入口；
                // 缩到最小高以下正文就摆不开了，那时宁可整窗盖在旧窗上面。
                if (y > top && bottom - y >= shortest
                        && (score.headerOverlap() > 0 || score.lostHeight() > 0)) {
                    Rect shorter = new Rect(left, y, origin.width(), bottom - y);
                    Score clipped = score(shorter, origin, blocked);
                    if (clipped.betterThan(score)) {
                        best = shorter;
                        score = clipped;
                    }
                }
                // 整高放不下又会压住控件时，把底边收到控件上沿，同样不缩到最小高以下。
                for (Rect control : blocked.controls()) {
                    int height = control.y() - GAP - y;
                    if (y < frame.y() || height < shortest || height >= origin.height()) {
                        continue;
                    }
                    Rect above = new Rect(left, y, origin.width(), height);
                    Score cleared = score(above, origin, blocked);
                    if (cleared.betterThan(score)) {
                        best = above;
                        score = cleared;
                    }
                }
            }
        }
        return best;
    }

    private static Score score(Rect bounds, Rect origin, Blocked blocked) {
        long headerOverlap = 0;
        long overlap = 0;
        for (Rect other : blocked.windows()) {
            // 新窗口在最上层，先保留旧标题，再尽量保留双方的正文。
            int width = intersection(bounds.x(), bounds.width(), other.x(), other.width());
            int height = intersection(bounds.y(), bounds.height(), other.y(), other.height());
            int header = Math.min(WINDOW_HEADER_HEIGHT, other.height());
            headerOverlap += (long) width * intersection(bounds.y(), bounds.height(), other.y(), header);
            overlap += (long) width * height;
        }
        long controlOverlap = 0;
        for (Rect control : blocked.controls()) {
            controlOverlap += (long) intersection(bounds.x(), bounds.width(), control.x(), control.width())
                    * intersection(bounds.y(), bounds.height(), control.y(), control.height());
        }
        int distance = Math.abs(bounds.x() - origin.x()) + Math.abs(bounds.y() - origin.y());
        return new Score(headerOverlap, controlOverlap, origin.height() - bounds.height(), overlap, distance);
    }

    private static int intersection(int a, int lengthA, int b, int lengthB) {
        return Math.max(0, Math.min(a + lengthA, b + lengthB) - Math.max(a, b));
    }

    /** 已占的地方：开着的窗口，和这些窗口里要露出来的控件。 */
    private record Blocked(List<Rect> windows, List<Rect> controls) { }

    private record Score(long headerOverlap, long controlOverlap, int lostHeight, long overlap, int distance) {
        boolean betterThan(Score other) {
            // 能看见标题的完整窗口优先；同样大的候选再按遮盖面积和移动距离选。
            if (headerOverlap != other.headerOverlap) {
                return headerOverlap < other.headerOverlap;
            }
            if (controlOverlap != other.controlOverlap) {
                return controlOverlap < other.controlOverlap;
            }
            if (lostHeight != other.lostHeight) {
                return lostHeight < other.lostHeight;
            }
            if (overlap != other.overlap) {
                return overlap < other.overlap;
            }
            return distance < other.distance;
        }
    }
}
