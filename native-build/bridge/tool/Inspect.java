import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import java.io.File;
import java.util.*;

/** Prints the superclass chain of a class across dex files and the methods matching a filter. */
public class Inspect {
    public static void main(String[] args) throws Exception {
        Map<String, ClassDef> all = new HashMap<>();
        Map<String, String> where = new HashMap<>();
        for (int i = 2; i < args.length; i++) {
            for (ClassDef c : DexFileFactory.loadDexFile(new File(args[i]), Opcodes.forApi(26)).getClasses()) {
                all.put(c.getType(), c); where.put(c.getType(), new File(args[i]).getName());
            }
        }
        String t = args[0];
        Set<String> names = new HashSet<>(Arrays.asList(args[1].split(",")));
        while (t != null && all.containsKey(t)) {
            ClassDef c = all.get(t);
            System.out.println(t + " [" + where.get(t) + "] flags=" + c.getAccessFlags());
            for (Method m : c.getMethods()) {
                if (names.contains(m.getName())) {
                    System.out.println("   " + m.getName() + m.getParameterTypes() + m.getReturnType()
                        + " flags=" + m.getAccessFlags() + " regs=" + (m.getImplementation() == null ? -1 : m.getImplementation().getRegisterCount()));
                }
            }
            t = c.getSuperclass();
        }
        System.out.println("stops at " + t);
    }
}
