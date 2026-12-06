import com.reandroid.app.AndroidManifest;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Adds dev.mozkey.bridge.SettingsActivity ("Mozkey 設定"; opened from the settings list, not the launcher) to AndroidManifest.xml. */
public class AddSettingsActivity {
    static final String NAME = "dev.mozkey.bridge.SettingsActivity";

    public static void main(String[] args) throws Exception {
        AndroidManifestBlock m;
        try (InputStream in = new FileInputStream(args[0])) {
            m = AndroidManifestBlock.load(in);
        }
        ResXmlElement app = m.getApplicationElement();
        ResXmlElement a = app.newElement(AndroidManifest.TAG_activity);
        a.getOrCreateAndroidAttribute(AndroidManifest.NAME_name, AndroidManifest.ID_name).setValueAsString(NAME);
        a.getOrCreateAndroidAttribute(AndroidManifest.NAME_exported, AndroidManifest.ID_exported).setValueAsBoolean(false);
        a.getOrCreateAndroidAttribute(AndroidManifest.NAME_label, AndroidManifest.ID_label).setValueAsString("Mozkey 設定");
        m.refreshFull();
        try (OutputStream out = new FileOutputStream(args[1])) {
            m.writeBytes(out);
        }
    }
}
