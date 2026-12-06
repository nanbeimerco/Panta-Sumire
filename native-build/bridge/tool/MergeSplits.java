import com.reandroid.apk.ApkBundle;
import com.reandroid.apk.ApkModule;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import java.io.File;

/**
 * Merges an installed app's base.apk and config splits (density, abi) into one APK, like
 * APKEditor's "m" command. Usage: MergeSplits <dir with base.apk and split_*.apk> <out.apk>
 */
public class MergeSplits {
    public static void main(String[] args) throws Exception {
        ApkBundle bundle = new ApkBundle();
        bundle.loadApkDirectory(new File(args[0]), false);
        ApkModule merged = bundle.mergeModules(false);
        AndroidManifestBlock manifest = merged.getAndroidManifest();
        ResXmlElement root = manifest.getManifestElement();
        ResXmlElement app = manifest.getApplicationElement();
        // isSplitRequired, requiredSplitTypes, splitTypes
        for (int id : new int[] {0x01010591, 0x0101064e, 0x0101064f}) {
            root.removeAttributesWithId(id);
            app.removeAttributesWithId(id);
        }
        app.removeElementsIf(e -> {
            if (!"meta-data".equals(e.getName())) return false;
            ResXmlAttribute name = e.searchAttributeByResourceId(0x01010003);
            String v = name == null ? "" : name.getValueAsString();
            return v.startsWith("com.android.vending.splits") || v.startsWith("com.android.stamp.");
        });
        merged.refreshManifest();
        merged.refreshTable();
        merged.writeApk(new File(args[1]));
        System.out.println("merged " + bundle.getApkModuleList().size() + " modules into " + args[1]);
    }
}
