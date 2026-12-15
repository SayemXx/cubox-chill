package app.moviebox.mobile;

import android.net.Uri;
import androidx.media3.common.ParserException;
import androidx.media3.extractor.*;
import androidx.media3.extractor.mkv.MatroskaExtractor;
import androidx.media3.extractor.text.DefaultSubtitleParserFactory;
import java.util.List;
import java.util.Map;

/** Keep native cues when available. Otherwise build a seek map as MKV clusters arrive. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class HubExtractors implements ExtractorsFactory {
    private final DefaultExtractorsFactory defaults = new DefaultExtractorsFactory();
    private final int flags;
    HubExtractors(boolean sequential) {
        flags = sequential ? MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES : 0;
    }
    @Override public Extractor[] createExtractors() { return wrap(defaults.createExtractors()); }
    @Override public Extractor[] createExtractors(Uri uri, Map<String,List<String>> headers) {
        return wrap(defaults.createExtractors(uri, headers));
    }
    private Extractor[] wrap(Extractor[] extractors) {
        for (int i=0; i<extractors.length; i++) {
            if (!(extractors[i] instanceof MatroskaExtractor)) continue;
            ClusterIndex index = new ClusterIndex();
            MatroskaExtractor mkv = new MatroskaExtractor(new DefaultSubtitleParserFactory(), flags) {
                long scaleNs = 1_000_000L, payload = -1;
                @Override protected void startMasterElement(int id,long position,long size) throws ParserException {
                    super.startMasterElement(id,position,size);
                    if (id == 0x1F43B675) payload = position; // first child, before Timestamp
                }
                @Override protected void integerElement(int id,long value) throws ParserException {
                    super.integerElement(id,value);
                    if (id == 0x2AD7B1 && value > 0) scaleNs = value;
                    if (id == 0xE7 && payload >= 0) {
                        index.record(Math.round(value * (scaleNs / 1000.0)),payload);
                        payload = -1;
                    }
                }
                @Override public void seek(long position,long timeUs) {
                    payload = -1;
                    super.seek(position,timeUs);
                }
            };
            extractors[i] = new ForwardingExtractor(mkv) {
                @Override public void init(ExtractorOutput output) {
                    super.init(new ForwardingExtractorOutput(output) {
                        @Override public void seekMap(SeekMap map) {
                            if (map.isSeekable()) { super.seekMap(map); return; }
                            super.seekMap(new SeekMap() {
                                public boolean isSeekable() { return true; }
                                public long getDurationUs() { return map.getDurationUs(); }
                                public SeekPoints getSeekPoints(long timeUs) {
                                    long[] point = index.before(timeUs);
                                    return new SeekPoints(new SeekPoint(point[0],point[1]));
                                }
                            });
                        }
                    });
                }
            };
        }
        return extractors;
    }
}
