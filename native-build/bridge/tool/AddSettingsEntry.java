import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlDocument;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import com.reandroid.arsc.value.Entry;
import com.reandroid.arsc.value.ValueType;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Puts a "Mozkey 設定" entry in Gboard's settings list, right after PixelBoard's "Advanced settings".
 *
 *   AddSettingsEntry <resources.arsc in> <out> <icon path in apk> <settings xml in> <out> [<xml in> <out>...]
 *
 * The icon (a compiled vector drawable stored at the given path) is added to the table as a new
 * drawable; the entry copies the Advanced settings one (its tag and attributes), then sets its own
 * title, key, icon and intent.
 */
public class AddSettingsEntry {
    static final String PATCHES = "GboardPatchesSettingsActivity";
    static final String ACTIVITY = "dev.mozkey.bridge.SettingsActivity";

    public static void main(String[] args) throws Exception {
        TableBlock table;
        try (InputStream in = new FileInputStream(args[0])) {
            table = TableBlock.load(in);
        }
        PackageBlock pkg = table.pickOne();
        com.reandroid.arsc.container.SpecTypePair drawables = pkg.getOrCreateSpecTypePair("drawable");
        int index = drawables.getHighestEntryCount();
        Entry icon = drawables.getOrCreateTypeBlock("").getOrCreateEntry(index);
        icon.setName("mozkey_settings_icon", true);
        icon.setValueAsString(args[2]);
        int iconId = icon.getResourceId();
        table.refreshFull();
        try (OutputStream out = new FileOutputStream(args[1])) {
            table.writeBytes(out);
        }
        System.out.printf("icon id 0x%08x%n", iconId);
        for (int i = 3; i + 1 < args.length; i += 2) patch(args[i], args[i + 1], iconId);
    }

    static void patch(String in, String out, int iconId) throws Exception {
        ResXmlDocument doc = new ResXmlDocument();
        try (InputStream s = new FileInputStream(in)) {
            doc.readBytes(s);
        }
        ResXmlElement advanced = null;
        for (Iterator<?> it = doc.getDocumentElement().recursiveElements(); it.hasNext();) {
            ResXmlElement e = (ResXmlElement) it.next();
            if (!"intent".equals(e.getName())) continue;
            ResXmlAttribute target = e.searchAttributeByName("targetClass");
            if (target != null && String.valueOf(target.getValueAsString()).endsWith(PATCHES)) {
                advanced = e.getParentElement();
                break;
            }
        }
        if (advanced == null) throw new IllegalStateException("no Advanced settings entry in " + in);
        ResXmlElement entry = advanced.getParentElement().newElement(advanced.getName());
        List<ResXmlAttribute> attrs = new ArrayList<>();
        for (Iterator<ResXmlAttribute> it = advanced.getAttributes(); it.hasNext();) attrs.add(it.next());
        for (ResXmlAttribute a : attrs) {
            ResXmlAttribute c = entry.getOrCreateAndroidAttribute(a.getName(), a.getNameId());
            switch (a.getName()) {
                case "title":
                    c.setValueAsString("Mozkey 設定");
                    break;
                case "key":
                    c.setValueAsString("mozkey_settings");
                    break;
                case "icon":
                    c.setValueType(ValueType.REFERENCE);
                    c.setData(iconId);
                    break;
                default:
                    if (a.getValueType() == ValueType.STRING) {
                        c.setValueAsString(a.getValueAsString());
                    } else {
                        c.setValueType(a.getValueType());
                        c.setData(a.getData());
                    }
            }
        }
        ResXmlElement advancedIntent = advanced.getElement("intent");
        ResXmlElement intent = entry.newElement("intent");
        List<ResXmlAttribute> intentAttrs = new ArrayList<>();
        for (Iterator<ResXmlAttribute> it = advancedIntent.getAttributes(); it.hasNext();) intentAttrs.add(it.next());
        for (ResXmlAttribute a : intentAttrs) {
            ResXmlAttribute c = intent.getOrCreateAndroidAttribute(a.getName(), a.getNameId());
            c.setValueAsString("targetClass".equals(a.getName()) ? ACTIVITY : a.getValueAsString());
        }
        doc.refreshFull();
        try (OutputStream s = new FileOutputStream(out)) {
            doc.writeBytes(s);
        }
        System.out.println("entry added to " + in);
    }
}
