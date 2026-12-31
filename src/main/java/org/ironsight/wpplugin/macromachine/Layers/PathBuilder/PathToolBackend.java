package org.ironsight.wpplugin.macromachine.Layers.PathBuilder;

import static java.lang.Math.*;
import static org.ironsight.wpplugin.macromachine.Layers.PathBuilder.FloatTile.IGNORE_VALUE;
import static org.pepsoft.util.swing.TiledImageViewer.TILE_SIZE;
import static org.pepsoft.util.swing.TiledImageViewer.TILE_SIZE_BITS;

import java.util.*;
import java.util.List;
import java.util.function.Function;
import javax.vecmath.Point2f;
import javax.vecmath.Point3i;
import javax.vecmath.Point4f;
import org.ironsight.wpplugin.rivertool.API.RiverTool;
import org.ironsight.wpplugin.rivertool.API.RiverToolAPI;
import org.ironsight.wpplugin.rivertool.operations.River.RiverHandleInformation;
import org.ironsight.wpplugin.rivertool.pathing.PointType;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.Tile;
import org.pepsoft.worldpainter.layers.Layer;
import org.pepsoft.worldpainter.painting.Paint;

public class PathToolBackend
{

    static class PathResult
    {
        public final List<Point4f> path;
        public final HashMap<Point4f, Integer> handlesToPathIndex;

        PathResult(List<Point4f> path, HashMap<Point4f, Integer> handlesToPathIndex) {
            this.path = path;
            this.handlesToPathIndex = handlesToPathIndex;
        }
    }

    static PathResult getPathFromNodes(List<Point4f> nodes, float handleStrength) {
        var handles = new ArrayList<Point4f>();
        for (Point4f node : nodes) {
            // consecutive nodes on the same block are one point of the curve: a zero length
            // segment breaks the curve maths ("not strictly monotone" with -ea, a
            // degenerate curve without). Moving, snapping, randomizing or subdividing can
            // put neighbouring nodes on the same block.
            if (!handles.isEmpty() && sameBlock(handles.getLast(), node))
                continue;
            handles.add(PathNode.copyOf(node));
        }
        if (handles.isEmpty())
            return new PathResult(List.of(), new HashMap<>());
        if (handles.size() == 1) {
            var first = handles.getFirst();
            handles.addFirst(besides(first, .1f));
            handles.addFirst(besides(first, .2f));
            handles.addFirst(besides(first, .3f));
        } else if (handles.size() == 2) {
            handles.addFirst(besides(handles.getFirst(), .1f));
            handles.addFirst(besides(handles.getFirst(), .1f));
        } else if (handles.size() == 3) {
            handles.addFirst(besides(handles.getFirst(), .1f));
        }
        return getPathFromHandles(handles, handleStrength);
    }

    private static Point4f besides(Point4f node, float dx) {
        return new PathNode(node.x + dx, node.y, node.z, node.w, PathNode.riverbedOf(node));
    }

    private static boolean sameBlock(Point4f a, Point4f b) {
        return Math.round(a.x) == Math.round(b.x) && Math.round(a.y) == Math.round(b.y);
    }

    static PathResult getPathFromHandles(List<Point4f> handles, float handleStrength) {
        var api = RiverTool.create();
        var handlesData = handles.stream()
                .map(p -> new float[]{p.x, p.y, p.z, p.w, handleStrength})
                .map(RiverToolAPI.PositionInformation::new)
                .toList();
        PointType type = new PointType(new RiverHandleInformation.RiverInformation[]{
                new RiverHandleInformation.RiverInformation(0, "POINT_HEIGHT", "point height absolute", -10000, 10000),
                new RiverHandleInformation.RiverInformation(1, "BRUSH_RADIUS", "radius", 0, 10000),}, 2);
        type.handleStrengthIndex = 4;

        var path = api.handlesToConnectedBezierPath(handlesData, type);
        var curve = path.stream()
                .map(p -> p.data)
                .<Point4f>map(arr -> new PathNode(arr[0], arr[1], arr[2], arr[3], Riverbed.DEFAULT))
                .toList();
        var handlesToPathIndex = new HashMap<Point4f, Integer>(handles.size());
        int next = 0;
        for (Point4f handle : handles) {
            int index = indexOnCurve(curve, handle, next);
            if (index < 0)
                continue;
            handlesToPathIndex.put(handle, index);
            next = index + 1;
        }

        monotoneHeightAndRadius(curve, handles, handlesToPathIndex);
        riverbedsBetweenNodes(curve, handles);
        return new PathResult(curve, handlesToPathIndex);
    }

    /**
     * Where the curve passes a handle, from point {@code start} on; -1 for the ones
     * that only pad a short path and do not lie on the curve.
     */
    private static int indexOnCurve(List<Point4f> curve, Point4f handle, int start) {
        for (int i = start; i < curve.size(); i++)
            if (curve.get(i).x == handle.x && curve.get(i).y == handle.y)
                return i;
        return -1;
    }

    /**
     * Every point of the curve gets the riverbed of the nearest nodes around it
     * that have one, mixed by the distance along the curve; the default if none
     * has. Mutates the curve's points; their radius must be final.
     */
    private static void riverbedsBetweenNodes(List<Point4f> curve, List<Point4f> handles) {
        float[] along = distancesAlong(curve);
        int from = -1, next = 0;
        Riverbed before = Riverbed.DEFAULT;
        for (Point4f handle : handles) {
            int to = indexOnCurve(curve, handle, next);
            if (to < 0)
                continue;
            next = to + 1;
            var bed = PathNode.riverbedOf(handle);
            if (bed == null)
                continue;
            if (from < 0)
                before = bed;
            float start = along[Math.max(from, 0)], length = along[to] - start;
            for (int i = from + 1; i <= to; i++) {
                var point = (PathNode) curve.get(i);
                point.riverbed = Riverbed.between(before, bed, length > 0 ? (along[i] - start) / length : 1,
                        2 * point.w);
            }
            from = to;
            before = bed;
        }
        for (int i = from + 1; i < curve.size(); i++)
            ((PathNode) curve.get(i)).riverbed = before;
    }

    private static float[] distancesAlong(List<Point4f> curve) {
        float[] along = new float[curve.size()];
        for (int i = 1; i < curve.size(); i++) {
            Point4f a = curve.get(i - 1), b = curve.get(i);
            along[i] = along[i - 1] + (float) Math.hypot(b.x - a.x, b.y - a.y);
        }
        return along;
    }

    /**
     * Height and radius between the nodes from a monotone cubic over the distance
     * along the curve, not from the Bézier curve: that one swings past the nodes
     * (higher than both nodes around it, or lower). The Bézier keeps the path's
     * horizontal shape. Mutates the curve's points.
     */
    static void monotoneHeightAndRadius(List<Point4f> curve, List<Point4f> handles,
            Map<Point4f, Integer> handlesToPathIndex) {
        if (curve.isEmpty())
            return;
        float[] along = distancesAlong(curve);
        int count = 0;
        float[] knots = new float[handles.size()], heights = new float[handles.size()],
                radii = new float[handles.size()];
        for (Point4f handle : handles) {
            Integer index = handlesToPathIndex.get(handle);
            if (index == null || count > 0 && along[index] <= knots[count - 1])
                continue;
            knots[count] = along[index];
            heights[count] = handle.z;
            radii[count] = handle.w;
            count++;
        }
        if (count < 2)
            return;
        knots = java.util.Arrays.copyOf(knots, count);
        float[] z = MonotoneCubic.interpolate(knots, java.util.Arrays.copyOf(heights, count), along);
        float[] w = MonotoneCubic.interpolate(knots, java.util.Arrays.copyOf(radii, count), along);
        for (int i = 0; i < curve.size(); i++) {
            curve.get(i).z = z[i];
            curve.get(i).w = w[i];
        }
    }

    /**
     * takes path and cuts off anything before start.
     *
     * @param start
     * @param path
     * @return path starting with start and all following points
     */
    static List<Point4f> getPathStartingAt(Point4f start, Collection<Point4f> path) {
        ArrayList<Point4f> outPath = new ArrayList<>();
        boolean add = false;
        for (var p : path) {
            if (p.equals(start))
                add = true;
            if (add)
                outPath.add(p);
        }
        return outPath;
    }

    /**
     * generates path between positions, excludes startPos
     *
     * @param startPos
     * @param endPos
     */
    static ArrayList<Point4f> plotPathBetween(Point4f startPos, Point4f endPos) {
        ArrayList<Point4f> path = new ArrayList<>();
        float steps = max(abs(endPos.x - startPos.x), abs(endPos.y - startPos.y));
        path.ensureCapacity((int) ceil(steps));

        for (int i = 1; i < steps; i++) {
            float t = i / steps;
            Point4f interpolated = interpolate(endPos, startPos, t);
            path.add(interpolated);
        }
        path.add(endPos);
        return path;
    }

    static void forcePathToMinPos(List<Point4f> path, Function<Point4f, Float> getHeightAt) {
        for (Point4f point : path) {
            point.z = getHeightAt.apply(point);
        }
    }

    static FloatTile cloneHeightMapData(Tile tile) {
        var floatTile = new FloatTile(0);
        for (int xx = 0; xx < TILE_SIZE; xx++)
            for (int yy = 0; yy < TILE_SIZE; yy++) {
                floatTile.setValueAt(xx, yy, tile.getHeight(xx, yy));
            }
        return floatTile;
    }

    static void writeHeightMapDataToTile(FloatTile in, Tile out) {
        writeHeightMapDataToTile(in, null, out);
    }

    /**
     * Writes the new terrain. In the transition (outside the path radius, where
     * {@code pathWater} is {@link FloatTile#IGNORE_VALUE}) land stays land: a
     * column that was dry (its water level not above its terrain) and is lowered
     * below that water level gets its water lowered to the new terrain, so the
     * lowered bank does not reveal water that was hidden under the land. Columns
     * that were under water keep it.
     */
    static void writeHeightMapDataToTile(FloatTile in, FloatTile pathWater, Tile out) {
        for (int xx = 0; xx < TILE_SIZE; xx++)
            for (int yy = 0; yy < TILE_SIZE; yy++) {
                float value = in.getValueAt(xx, yy);
                if (value == IGNORE_VALUE)
                    continue;
                boolean transition = pathWater == null || pathWater.getValueAt(xx, yy) == IGNORE_VALUE;
                int level = out.getWaterLevel(xx, yy);
                boolean wasLand = level <= out.getIntHeight(xx, yy);
                out.setHeight(xx, yy, value);
                int height = out.getIntHeight(xx, yy);
                if (transition && wasLand && level > height)
                    out.setWaterLevel(xx, yy, height);
            }
    }

    static void writeWaterHeightDataToDimension(FloatTile affected, Tile out, boolean dontGoBelowExistingWaterlevel) {
        if (affected == null || out == null)
            return;
        for (int xx = 0; xx < TILE_SIZE; xx++)
            for (int yy = 0; yy < TILE_SIZE; yy++) {
                float value = affected.getValueAt(xx, yy);
                if (value != IGNORE_VALUE && (!dontGoBelowExistingWaterlevel || value > out.getWaterLevel(xx, yy)))
                    out.setWaterLevel(xx, yy, Math.round(affected.getValueAt(xx, yy)));
            }
    }

    static void writeBinaryLayerDataToDimension(FloatTile layerInput, Tile out, Layer binaryLayer) {
        if (layerInput == null || out == null)
            return;
        for (int xx = 0; xx < TILE_SIZE; xx++)
            for (int yy = 0; yy < TILE_SIZE; yy++) {
                float value = layerInput.getValueAt(xx, yy);
                if (value != IGNORE_VALUE)
                    out.setBitLayerValue(binaryLayer, xx, yy, value >= 1);
            }
    }

    static void writePaintDataToDimension(FloatTile in, Dimension out, Paint paint) {
        if (in == null || out == null || paint == null)
            return;
        int tileX = in.tilePosX << TILE_SIZE_BITS;
        int tileY = in.tilePosY << TILE_SIZE_BITS;
        for (int xx = 0; xx < TILE_SIZE; xx++)
            for (int yy = 0; yy < TILE_SIZE; yy++) {
                if (in.getValueAt(xx, yy) == 1)
                    paint.applyPixel(out, xx + tileX, yy + tileY);
            }
    }

    /**
     * Writes {@code value} through an action output where the path reaches: the bed
     * ({@code bed}: inside the radius, where {@code water} is set) or the
     * transition around it.
     */
    static void writeOutputToDimension(FloatTile strength, FloatTile water, Dimension out,
            org.ironsight.wpplugin.macromachine.operations.ValueProviders.IPositionValueSetter output, int value,
            boolean bed) {
        if (strength == null || water == null || out == null || output == null)
            return;
        int tileX = strength.tilePosX << TILE_SIZE_BITS;
        int tileY = strength.tilePosY << TILE_SIZE_BITS;
        for (int xx = 0; xx < TILE_SIZE; xx++)
            for (int yy = 0; yy < TILE_SIZE; yy++) {
                if (strength.getValueAt(xx, yy) <= 0)
                    continue;
                boolean inside = water.getValueAt(xx, yy) != IGNORE_VALUE;
                if (inside == bed)
                    output.setValueAt(out, xx + tileX, yy + tileY, value);
            }
    }

    static void forcePathOnlyDownhill(List<Point4f> path) {
        float previousZ = Float.MAX_VALUE;
        for (Point4f point : path) {
            point.z = Math.min(point.z, previousZ);
            previousZ = point.z;
        }
    }

    static void forceRadiusAtLeast(List<Point4f> path, float minRadius) {
        for (Point4f point : path) {
            point.w = Math.max(point.w, minRadius);
        }
    }

    public static List<Point4f> enforceSlopeLimit(List<Point4f> path, float slopeLimit) {
        if (slopeLimit == 0 || path.isEmpty()) {
            return path;
        }

        float maxDelta = slopeLimit / 16f;
        float previousZ = path.get(0).z;

        for (int i = 0; i < path.size(); i++) {
            Point4f pos = path.get(i);
            float z = pos.z;

            // Clamp the z difference to maxDelta
            if (Math.abs(z - previousZ) > maxDelta) {
                z = previousZ + Math.copySign(maxDelta, z - previousZ);
            }

            // Mutate the existing Point4f in the list
            pos.z = z;
            previousZ = z;
        }

        return path;
    }

    static Set<Point3i> collectTilesAroundPath(Collection<Point4f> path, float radiusMultiplier) {
        HashSet<Point3i> tilePositions = new HashSet<>(path.size() / TILE_SIZE);
        for (Point4f pathPoint : path) {
            int tileRadius = (int) Math.ceil((pathPoint.w * radiusMultiplier) / TILE_SIZE);
            int x = Math.round(pathPoint.x) >> TILE_SIZE_BITS;
            int y = Math.round(pathPoint.y) >> TILE_SIZE_BITS;
            for (int xx = -tileRadius; xx <= tileRadius; xx++)
                for (int yy = -tileRadius; yy <= tileRadius; yy++) {
                    int tilex = x + xx;
                    int tiley = y + yy;
                    Point3i tilePos = new Point3i(tilex, tiley, 0);
                    tilePositions.add(tilePos);
                }
        }
        return tilePositions;
    }

    private static Point4f interpolate(Point4f a, Point4f b, float t) {
        Point4f out = new Point4f(b);
        out.interpolate(a, t);
        return out;
    }

    protected static double xyDistSq(Point4f a, Point4f b) {
        float dX = a.x - b.x, dy = a.y - b.y;
        double dist = dX * dX + dy * dy;
        return dist;
    }

    protected static Point2i[] getMinMaxPos(ArrayList<Point4f> path) {
        Point2f start = new Point2f(Float.MAX_VALUE, Float.MAX_VALUE);
        Point2f end = new Point2f(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY);

        for (var p : path) {
            start.x = Math.min(start.x, p.x);
            start.y = Math.min(start.y, p.y);
            end.x = Math.max(end.x, p.x);
            end.y = Math.max(end.y, p.y);
        }

        return new Point2i[]{new Point2i(start.x, start.y), new Point2i(end.x, end.y)};
    }

    /**
     * collect all points whos radius will have an impact on the area defiend by
     * start and end
     *
     * @param start
     * @param end
     * @return
     */
    protected static ArrayList<Point4f> getSubPathFor(Point2i start, Point2i end, List<Point4f> path,
            float radiusMultiplier) {
        ArrayList<Point4f> subPath = new ArrayList<>();
        for (var pathPoint : path) {
            int radius = (int) Math.ceil(pathPoint.w * radiusMultiplier);
            if (contains(pathPoint, new Point2i(start.x - radius, start.y - radius),
                    new Point2i(end.x + radius, end.y + radius)))
                subPath.add(pathPoint);
        }
        return subPath;
    }

    private static boolean contains(Point4f query, Point2i start, Point2i end) {
        return query.x <= end.x && query.y <= end.y && query.x >= start.x && query.y >= start.y;
    }

    protected static FloatTile applyToTile(FloatTile heightInputTile, FloatTile paintOutput, FloatTile waterHeightTile,
            Point3i tilePos, CrossSectionShape filterCrossSection, ArrayList<Point4f> subPath,
            float transitionMultiplier, boolean digOutRiverBed) {
        if (heightInputTile == null)
            return null;
        if (subPath.isEmpty())
            return null;

        var ext = PathToolBackend.getMinMaxPos(subPath);
        QuadTree tree = new QuadTree(ext[0].x, ext[0].y, ext[1].x, ext[1].y);
        for (var p : subPath)
            tree.insert(new Point2i(p.x, p.y));

        HashMap<Point2i, Point4f> posToData = new HashMap<>();
        subPath.forEach(pathPoint -> {
            var pos = new Point2i(pathPoint.x, pathPoint.y);
            posToData.put(pos, pathPoint);
        });

        FloatTile outputTile = new FloatTile(0);
        outputTile.tilePosX = tilePos.x;
        outputTile.tilePosY = tilePos.y;
        waterHeightTile.tilePosX = tilePos.x;
        waterHeightTile.tilePosY = tilePos.y;
        for (int xx = 0; xx < TILE_SIZE; xx++)
            for (int yy = 0; yy < TILE_SIZE; yy++) {
                // find closest point
                var query = new Point2i((tilePos.x << TILE_SIZE_BITS) + xx, (tilePos.y << TILE_SIZE_BITS) + yy);
                var closestPos = tree.getClosest(query);
                var closest = posToData.get(closestPos);
                var distance = closest == null
                        ? Float.MAX_VALUE
                        : Math.sqrt(xyDistSq(closest, new Point4f(query.x, query.y, 0, 0)));

                // calculate height based on closest point and filter
                float originalHeight = heightInputTile.getValueAt(xx, yy);
                float outHeight;
                final float outWaterHeight;
                float filterStrength;
                if (closest == null || distance > closest.w * transitionMultiplier) {
                    // outside transition zone
                    outHeight = originalHeight;
                    filterStrength = 0;
                    outWaterHeight = IGNORE_VALUE;
                } else if (distance <= closest.w) { // its inside the radius
                    outWaterHeight = closest.z; // water level at path level
                    if (!digOutRiverBed) {
                        // use closest points attributes for this point
                        outHeight = closest.z;
                        filterStrength = 1;
                    } else {
                        // from the whole block the water is filled up to, not from the path's
                        // height: else the shore would fall dry where the river runs downhill
                        outHeight = Math.round(outWaterHeight)
                                - (float) PathNode.riverbedOf(closest).depthAt(closest.w, (float) distance);
                        filterStrength = 1;
                    }
                } else {
                    outWaterHeight = IGNORE_VALUE;

                    // transition with terrain
                    filterStrength = filterStrengthFor((float) distance, closest.w, transitionMultiplier,
                            filterCrossSection);
                    outHeight = filterStrength * closest.z + (1 - filterStrength) * originalHeight;
                }
                paintOutput.setValueAt(xx, yy, filterStrength);
                outputTile.setValueAt(xx, yy, outHeight);
                waterHeightTile.setValueAt(xx, yy, outWaterHeight);
            }

        waterHeightTile.calculateMinMax();
        outputTile.calculateMinMax();
        paintOutput.calculateMinMax();
        return outputTile;
    }

    protected static float filterStrengthFor(float distance, float maxDistance, float transitionMultiplier,
            CrossSectionShape filterCrossSection) {
        if (distance < maxDistance)
            return 1;
        float baseMaxDist = maxDistance * transitionMultiplier - maxDistance;
        float thisDist = distance - maxDistance;
        float distanceT = 1 - Math.min(1, Math.max(0, (float) (thisDist / baseMaxDist)));
        assert distanceT >= 0 && distanceT <= 1;
        float filterStrength = filterCrossSection.getStrengthAt(distanceT);
        return filterStrength;
    }
}
