import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import java.io.File;

/** Lists classes implementing an interface and whether they define a method. args: iface method dex... */
public class Impls {
    public static void main(String[] a) throws Exception {
        for (int i = 2; i < a.length; i++)
            for (ClassDef c : DexFileFactory.loadDexFile(new File(a[i]), Opcodes.forApi(26)).getClasses())
                if (c.getInterfaces().contains(a[0])) {
                    boolean has = false;
                    for (Method m : c.getMethods()) has |= m.getName().equals(a[1]);
                    System.out.println(new File(a[i]).getName() + " " + c.getType() + " super=" + c.getSuperclass() + " defines=" + has);
                }
    }
}
