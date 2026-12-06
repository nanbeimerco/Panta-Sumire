import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.io.File;

/** Lists methods that load an int constant (args: hex dex...). */
public class FindConst {
    public static void main(String[] a) throws Exception {
        long v = Long.parseLong(a[0], 16);
        for (int i = 1; i < a.length; i++)
            for (ClassDef c : DexFileFactory.loadDexFile(new File(a[i]), Opcodes.forApi(26)).getClasses())
                for (Method m : c.getMethods()) {
                    if (m.getImplementation() == null) continue;
                    for (Instruction ins : m.getImplementation().getInstructions())
                        if (ins instanceof WideLiteralInstruction && (((WideLiteralInstruction) ins).getWideLiteral() & 0xffffffffL) == v)
                            System.out.println(new File(a[i]).getName() + " " + c.getType() + "->" + m.getName() + m.getParameterTypes());
                }
    }
}
