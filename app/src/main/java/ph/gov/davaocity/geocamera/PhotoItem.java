package ph.gov.davaocity.geocamera;

import android.net.Uri;

public class PhotoItem {
    public final Uri uri;
    public final String name;
    public final String path;
    public final long dateTaken;

    public PhotoItem(Uri uri, String name, String path, long dateTaken) {
        this.uri = uri;
        this.name = name;
        this.path = path;
        this.dateTaken = dateTaken;
    }
}
