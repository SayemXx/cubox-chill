package app.moviebox.mobile;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClusterIndexTest {
    @Test public void seekInBothDirectionsUsesEarlierObservedData() {
        ClusterIndex index = new ClusterIndex();
        assertArrayEquals(new long[]{0,0}, index.before(10_000_000));
        index.record(0, 512);
        index.record(5_000_000, 177777);
        index.record(12_000_000, 940000);
        assertArrayEquals(new long[]{12_000_000,940000},index.before(60_000_000));
        assertArrayEquals(new long[]{5_000_000,177777},index.before(12_500_000));
        assertArrayEquals(new long[]{0,512},index.before(2_000_000));
        assertArrayEquals(new long[]{0,0},index.before(0));
    }
}
