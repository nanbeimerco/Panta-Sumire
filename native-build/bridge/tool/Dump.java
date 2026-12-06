import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.io.File;

/** Dumps instructions of methods: args class method dex... */
public class Dump {
    public static void main(String[] a) throws Exception {
        for (int i = 2; i < a.length; i++)
            for (ClassDef c : DexFileFactory.loadDexFile(new File(a[i]), Opcodes.forApi(26)).getClasses()) {
                if (!c.getType().equals(a[0])) continue;
                System.out.println(c.getType() + " super=" + c.getSuperclass() + " ifaces=" + c.getInterfaces());
                for (Method m : c.getMethods()) {
                    if (!m.getName().equals(a[1]) || m.getImplementation() == null) continue;
                    System.out.println(" " + m.getName() + m.getParameterTypes() + m.getReturnType());
                    for (Instruction ins : m.getImplementation().getInstructions())
                        System.out.println("    " + ins.getOpcode() + (ins instanceof ReferenceInstruction ? " " + ((ReferenceInstruction) ins).getReference() : ""));
                }
            }
    }
}
