import com.reandroid.arsc.array.ResValueMapArray;
import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.container.SpecTypePair;
import com.reandroid.arsc.value.Entry;
import com.reandroid.arsc.value.ResValueMap;
import com.reandroid.arsc.value.ValueType;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Adds a built-in color theme to Gboard's theme picker.
 *
 *   AddTheme <resources.arsc in> <out> <theme spec> <title> <list array id> <name pairs array id>
 *
 * The picker lists the specs of one string array ("assets:theme_package_metadata_*.binarypb");
 * another array pairs each spec with its title. Both get the new theme at their end.
 */
public class AddTheme {
    public static void main(String[] args) throws Exception {
        TableBlock table;
        try (InputStream in = new FileInputStream(args[0])) {
            table = TableBlock.load(in);
        }
        PackageBlock pkg = table.pickOne();
        int spec = addString(pkg, "mozkey_theme_spec", args[2]);
        int title = addString(pkg, "mozkey_theme_title", args[3]);
        append(pkg, Integer.decode(args[4]), spec);
        append(pkg, Integer.decode(args[5]), spec, title);
        table.refreshFull();
        try (OutputStream out = new FileOutputStream(args[1])) {
            table.writeBytes(out);
        }
        System.out.printf("theme %s: spec 0x%08x title 0x%08x%n", args[3], spec, title);
    }

    static int addString(PackageBlock pkg, String name, String value) {
        SpecTypePair strings = pkg.getOrCreateSpecTypePair("string");
        Entry e = strings.getOrCreateTypeBlock("").getOrCreateEntry(strings.getHighestEntryCount());
        e.setName(name, true);
        e.setValueAsString(value);
        return e.getResourceId();
    }

    static void append(PackageBlock pkg, int arrayId, int... refs) {
        Entry e = pkg.getResource(arrayId).get();
        ResValueMapArray items = e.getResValueMapArray();
        for (int ref : refs) {
            int name = ((ResValueMap) items.get(items.size() - 1)).getNameId() + 1;  // ^index_N
            ResValueMap m = items.createNext();
            m.setNameId(name);
            m.setValueType(ValueType.REFERENCE);
            m.setData(ref);
        }
        e.getResTableMapEntry().refresh();
    }
}
