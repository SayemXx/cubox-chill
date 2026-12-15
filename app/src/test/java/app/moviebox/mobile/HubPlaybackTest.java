package app.moviebox.mobile;
import org.junit.Test;
import static org.junit.Assert.*;

public class HubPlaybackTest {
    @Test public void acceptsExactOffsetOnly() {
        assertTrue(HubPlayback.valid(206,"bytes 1048576-1048577/50000000",null));
        assertFalse(HubPlayback.valid(200,"bytes 1048576-1048577/50000000",null));
        assertFalse(HubPlayback.valid(206,"bytes 0-1/50000000",null));
        assertFalse(HubPlayback.valid(206,"bytes 1048576-1048577/50000000","gzip"));
        assertFalse(HubPlayback.valid(206,null,null));
    }
}
