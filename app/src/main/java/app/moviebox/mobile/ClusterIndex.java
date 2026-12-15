package app.moviebox.mobile;

import java.util.TreeMap;

/** Observed MKV cluster payloads. Never guess a byte offset from average bitrate. */
final class ClusterIndex {
    private final TreeMap<Long,Long> offsets = new TreeMap<>();
    synchronized void record(long timeUs, long offset) {
        if (timeUs >= 0 && offset > 0) offsets.putIfAbsent(timeUs, offset);
    }
    synchronized long[] before(long targetUs) {
        // Include a preceding cluster for codecs needing keyframe preroll.
        var point = offsets.floorEntry(targetUs - 1_000_000L);
        return point == null ? new long[]{0,0} : new long[]{point.getKey(),point.getValue()};
    }
}
