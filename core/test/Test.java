import com.aly.audiotagger.core.*;
import java.io.File;
import java.nio.file.Files;
import java.util.List;

public class Test {
    public static void main(String[] a) throws Exception {
        String cmd = a[0];
        File f = new File(a[1]);
        if (cmd.equals("read")) {
            TagData d = TagEngine.read(f);
            dump(d);
        } else if (cmd.equals("write")) {
            TagData d = new TagData();
            d.title = a[3]; d.artist = a[4]; d.album = a[5]; d.albumArtist = a[6];
            d.year = a[7]; d.genre = a[8]; d.track = a[9];
            if (!a[2].equals("-")) {
                d.cover = Files.readAllBytes(new File(a[2]).toPath());
                d.coverMime = TagEngine.mimeOf(d.cover);
            }
            if (a.length > 10 && a[10].equals("removecover")) d.removeCover = true;
            TagEngine.Result r = TagEngine.write(f, d);
            System.out.println("tagtype=" + r.tagType);
            for (Change c : r.changes) System.out.println("CHANGED " + c.key + " | " + c.before + " -> " + c.after);
            System.out.println("changes=" + r.changes.size());
            dump(r.after);
        } else if (cmd.equals("cover")) {
            byte[] b = TagEngine.readCover(f);
            System.out.println(b == null ? "cover=none" : "cover=" + b.length + " bytes mime=" + TagEngine.mimeOf(b));
        }
    }

    static void dump(TagData d) {
        System.out.println("format=" + d.format + " dur=" + d.durationMs);
        System.out.println("title=" + d.title);
        System.out.println("artist=" + d.artist);
        System.out.println("album=" + d.album);
        System.out.println("albumArtist=" + d.albumArtist);
        System.out.println("year=" + d.year);
        System.out.println("genre=" + d.genre);
        System.out.println("track=" + d.track);
        System.out.println("hasCover=" + d.hasCover + " " + d.coverWidth + "x" + d.coverHeight + " mime=" + d.coverMime);
    }
}
