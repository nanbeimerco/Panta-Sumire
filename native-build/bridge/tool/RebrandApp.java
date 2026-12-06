import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.chunk.TypeBlock;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import com.reandroid.arsc.container.SpecTypePair;
import com.reandroid.arsc.value.Entry;
import com.reandroid.arsc.value.ResValue;
import com.reandroid.arsc.value.ValueType;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Iterator;

/**
 * Rebrands user-visible app labels from PixelBoard / PixelBoard Mozkey to Panta in
 * AndroidManifest.xml and resources.arsc without changing the package ID or class names.
 *
 *   RebrandApp <AndroidManifest in> <out> <resources.arsc in> <out>
 */
public class RebrandApp {
    static String rebrand(String s) {
        if (s == null) return null;
        String r = s.replace("PixelBoard Mozkey", "Panta")
            .replace("PixelBoard-Mozkey", "Panta")
            .replace("PixelBoard", "Panta");
        return r.equals(s) ? null : r;
    }

    public static void main(String[] args) throws Exception {
        // 1. Rebrand AndroidManifest.xml android:label attributes
        AndroidManifestBlock m;
        try (InputStream in = new FileInputStream(args[0])) {
            m = AndroidManifestBlock.load(in);
        }
        int manifestChanged = 0;
        for (Iterator<?> it = m.getDocumentElement().recursiveElements(); it.hasNext();) {
            ResXmlElement e = (ResXmlElement) it.next();
            ResXmlAttribute label = e.searchAttributeByName("label");
            if (label != null && label.getValueType() == ValueType.STRING) {
                String updated = rebrand(label.getValueAsString());
                if (updated != null) {
                    label.setValueAsString(updated);
                    manifestChanged++;
                }
            }
        }
        m.refreshFull();
        try (OutputStream out = new FileOutputStream(args[1])) {
            m.writeBytes(out);
        }

        // 2. Rebrand resources.arsc string resources
        TableBlock table;
        try (InputStream in = new FileInputStream(args[2])) {
            table = TableBlock.load(in);
        }
        int arscChanged = 0;
        for (PackageBlock pkg : table.listPackages()) {
            SpecTypePair strings = pkg.getSpecTypePair("string");
            if (strings == null) continue;
            for (TypeBlock tb : strings) {
                for (Entry entry : tb) {
                    if (entry == null || entry.isNull() || entry.isComplex()) continue;
                    ResValue v = entry.getResValue();
                    if (v == null || v.getValueType() != ValueType.STRING) continue;
                    String updated = rebrand(v.getValueAsString());
                    if (updated != null) {
                        v.setValueAsString(updated);
                        arscChanged++;
                    }
                }
            }
        }
        table.refreshFull();
        try (OutputStream out = new FileOutputStream(args[3])) {
            table.writeBytes(out);
        }
        System.out.printf("rebranded manifest labels: %d, arsc strings: %d%n", manifestChanged, arscChanged);
    }
}
