import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.io.File;

/** Lists methods that reference a method name (args: name dex...). */
public class FindCalls {
    public static void main(String[] a) throws Exception {
        for (int i = 1; i < a.length; i++)
            for (ClassDef c : DexFileFactory.loadDexFile(new File(a[i]), Opcodes.forApi(26)).getClasses())
                for (Method m : c.getMethods()) {
                    if (m.getImplementation() == null) continue;
                    for (Instruction ins : m.getImplementation().getInstructions())
                        if (ins instanceof ReferenceInstruction && ((ReferenceInstruction) ins).getReference() instanceof MethodReference) {
                            MethodReference r = (MethodReference) ((ReferenceInstruction) ins).getReference();
                            if (r.getName().equals(a[0]))
                                System.out.println(new File(a[i]).getName() + " " + c.getType() + "->" + m.getName() + "  calls " + ins.getOpcode() + " " + r.getDefiningClass());
                        }
                }
    }
}
