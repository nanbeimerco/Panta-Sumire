import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction30t;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Rewrites one Gboard dex file for Mozkey:
 *  - MozcJni.a(String, String) first calls MozkeyBridge.bind() (engine swap).
 *  - LatinIME gets getCurrentInputConnection() returning SoftCommit.wrap(super...) (soft commit).
 *  - The onUpdateSelection of LatinIME's ancestor first lets SoftCommit fix the composing range.
 * Usage: InjectBridge in.dex out.dex  (exit code 2 when nothing in the file was patched)
 */
public class InjectBridge {
    static final String MOZC_JNI = "Lcom/google/android/apps/inputmethod/libs/mozc/session/MozcJni;";
    static final String LATIN_IME = "Lcom/android/inputmethod/latin/LatinIME;";
    static final String IC = "Landroid/view/inputmethod/InputConnection;";
    static final String SOFT = "Ldev/mozkey/bridge/SoftCommit;";
    static final String STRIP = "Ldev/mozkey/bridge/SegmentStrip;";
    static final String IMS = "Landroid/inputmethodservice/InputMethodService;";
    static final String VIEW = "Landroid/view/View;";
    static final String INSETS = "Landroid/inputmethodservice/InputMethodService$Insets;";

    public static void main(String[] args) throws Exception {
        String selectionClass = args.length > 2 ? args[2] : "Lpbk;";
        DexFile dex = DexFileFactory.loadDexFile(new File(args[0]), Opcodes.forApi(26));
        int patched = 0;
        List<ClassDef> classes = new ArrayList<>();
        for (ClassDef c : dex.getClasses()) {
            List<Method> methods = new ArrayList<>();
            boolean changed = false;
            for (Method m : c.getMethods()) {
                Method r = m;
                if (c.getType().equals(MOZC_JNI) && m.getName().equals("a") && m.getReturnType().equals("Z")
                        && m.getParameterTypes().size() == 2 && m.getImplementation() != null) {
                    MutableMethodImplementation impl = new MutableMethodImplementation(m.getImplementation());
                    impl.addInstruction(0, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0,
                        new ImmutableMethodReference("Ldev/mozkey/bridge/MozkeyBridge;", "bind", List.of(), "V")));
                    r = rebuild(m, impl);
                } else if (c.getType().equals(selectionClass) && m.getName().equals("onUpdateSelection")
                        && m.getParameterTypes().size() == 6 && m.getImplementation() != null) {
                    MutableMethodImplementation impl = new MutableMethodImplementation(m.getImplementation());
                    int regs = impl.getRegisterCount();
                    int p1 = regs - 6;  // first int parameter; this = regs - 7
                    impl.addInstruction(0, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, p1, 6,
                        new ImmutableMethodReference(SOFT, "fixSelection",
                            List.of("I", "I", "I", "I", "I", "I"), "I")));
                    impl.addInstruction(1, new BuilderInstruction11x(Opcode.MOVE_RESULT, p1 + 4));
                    impl.addInstruction(2, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0,
                        new ImmutableMethodReference(SOFT, "fixedCandEnd", List.of(), "I")));
                    impl.addInstruction(3, new BuilderInstruction11x(Opcode.MOVE_RESULT, p1 + 5));
                    r = rebuild(m, impl);
                } else if (c.getType().equals(selectionClass) && m.getName().equals("onComputeInsets")
                        && m.getParameterTypes().size() == 1 && m.getImplementation() != null) {
                    // Every return-void jumps to a tail that lets the segment strip adjust the insets.
                    MutableMethodImplementation impl = new MutableMethodImplementation(m.getImplementation());
                    int regs = impl.getRegisterCount();
                    List<Integer> returns = new ArrayList<>();
                    List<? extends Instruction> ins = impl.getInstructions();
                    for (int i = 0; i < ins.size(); i++) if (ins.get(i).getOpcode() == Opcode.RETURN_VOID) returns.add(i);
                    int tail = ins.size();
                    impl.addInstruction(new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, regs - 2, 2,
                        new ImmutableMethodReference(STRIP, "fixInsets", List.of(IMS, INSETS), "V")));
                    impl.addInstruction(new BuilderInstruction10x(Opcode.RETURN_VOID));
                    Label tailLabel = impl.newLabelForIndex(tail);
                    for (int i : returns) impl.replaceInstruction(i, new BuilderInstruction30t(Opcode.GOTO_32, tailLabel));
                    r = rebuild(m, impl);
                }
                if (r != m) {
                    changed = true;
                    patched++;
                    System.out.println("patched " + c.getType() + "->" + m.getName() + m.getParameterTypes());
                }
                methods.add(r);
            }
            if (c.getType().equals(LATIN_IME)) {
                // public InputConnection getCurrentInputConnection() {
                //     return SoftCommit.wrap(super.getCurrentInputConnection()); }
                MutableMethodImplementation impl = new MutableMethodImplementation(2);
                impl.addInstruction(new BuilderInstruction35c(Opcode.INVOKE_SUPER, 1, 1, 0, 0, 0, 0,
                    new ImmutableMethodReference(c.getSuperclass(), "getCurrentInputConnection", List.of(), IC)));
                impl.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
                impl.addInstruction(new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0,
                    new ImmutableMethodReference(SOFT, "wrap", List.of(IC), IC)));
                impl.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
                impl.addInstruction(new BuilderInstruction11x(Opcode.RETURN_OBJECT, 0));
                methods.add(new ImmutableMethod(c.getType(), "getCurrentInputConnection", List.of(), IC,
                    AccessFlags.PUBLIC.getValue(), null, null, impl));
                // public void setInputView(View v) { super.setInputView(SegmentStrip.wrap(this, v)); }
                MutableMethodImplementation sv = new MutableMethodImplementation(2);
                sv.addInstruction(new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 0, 1, 0, 0, 0,
                    new ImmutableMethodReference(STRIP, "wrap", List.of(IMS, VIEW), VIEW)));
                sv.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 1));
                sv.addInstruction(new BuilderInstruction35c(Opcode.INVOKE_SUPER, 2, 0, 1, 0, 0, 0,
                    new ImmutableMethodReference(c.getSuperclass(), "setInputView", List.of(VIEW), "V")));
                sv.addInstruction(new BuilderInstruction10x(Opcode.RETURN_VOID));
                methods.add(new ImmutableMethod(c.getType(), "setInputView",
                    List.of(new com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter(VIEW, null, null)), "V",
                    AccessFlags.PUBLIC.getValue(), null, null, sv));
                System.out.println("added " + c.getType() + "->setInputView");
                changed = true;
                patched++;
                System.out.println("added " + c.getType() + "->getCurrentInputConnection");
            }
            classes.add(changed ? new ImmutableClassDef(c.getType(), c.getAccessFlags(), c.getSuperclass(),
                c.getInterfaces(), c.getSourceFile(), c.getAnnotations(), c.getFields(), methods) : c);
        }
        if (patched == 0) System.exit(2);
        DexPool pool = new DexPool(dex.getOpcodes());
        for (ClassDef c : classes) pool.internClass(c);
        pool.writeTo(new FileDataStore(new File(args[1])));
        System.out.println("wrote " + args[1]);
    }

    static Method rebuild(Method m, MutableMethodImplementation impl) {
        return new ImmutableMethod(m.getDefiningClass(), m.getName(), m.getParameters(), m.getReturnType(),
            m.getAccessFlags(), m.getAnnotations(), m.getHiddenApiRestrictions(), impl);
    }
}
