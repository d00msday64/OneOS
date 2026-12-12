// Unofficial (2026-12-09, Tab S8 Ultra, One UI 9.5): three apps in split screen on a Galaxy Tab.
//
// The S26 Ultra's framework.jar is built for a phone: com.samsung.android.rune.CoreRune.IS_TABLET_DEVICE is the
// compile-time constant false, and CoreRune's static initializer derives the multi-split flags from it
// (MW_MULTI_SPLIT and its ~25 companions, MW_PARALLEL_MULTI_SPLIT, MW_TASKBAR_INSETS), so WM Shell allowed two
// apps at most. Those flags are plain static fields read at runtime, so this patch sets them as a tablet build
// would, at the end of <clinit>, only when ro.build.characteristics says "tablet" (a phone keeps its values).
//
// Usage: java -cp smali-dexlib2.jar:guava.jar TabMultiSplit.java <in.dex> <out.dex>
// Exit 3 when <in.dex> does not define CoreRune (nothing written).
import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;

import java.io.File;
import java.util.*;

public class TabMultiSplit {
    static final String CLS = "Lcom/samsung/android/rune/CoreRune;";
    // Set true on a tablet (CoreRune: "= z63" and MW_PARALLEL_MULTI_SPLIT's z65, which is z63 on a tablet build).
    static final String[] ON = {
        "MW_TASKBAR_INSETS", "MW_MULTI_SPLIT", "MW_MULTI_SPLIT_ROUNDED_CORNER", "MW_SPLIT_LARGE_SCREEN_BOUNDS_POLICY",
        "MW_MULTI_SPLIT_SNAP_ALGORITHM", "MW_MULTI_SPLIT_CREATE_MODE", "MW_MULTI_SPLIT_FREE_POSITION",
        "MW_MULTI_SPLIT_FULL_TO_SPLIT_BY_GESTURE", "MW_MULTI_SPLIT_BOUNDS_POLICY",
        "MW_MULTI_SPLIT_BOUNDS_POLICY_IGNORING_CUTOUT", "MW_MULTI_SPLIT_BACKGROUND", "MW_MULTI_SPLIT_TASK_ORGANIZER",
        "MW_MULTI_SPLIT_TASK_VISIBILITY", "MW_MULTI_SPLIT_APP_PAIR", "MW_MULTI_SPLIT_DIVIDER",
        "MW_MULTI_SPLIT_CELL_DIVIDER", "MW_MULTI_SPLIT_NATURAL_RESIZING", "MW_MULTI_SPLIT_RECENT_TASKS",
        "MW_MULTI_SPLIT_SHELL_DUMP", "MW_MULTI_SPLIT_ENSURE_APP_SIZE", "MW_MULTI_SPLIT_ADJUST_FOR_IME",
        "MW_MULTI_SPLIT_ACCESSIBILITY", "MW_MULTI_SPLIT_LAUNCH_ADJACENT",
        "MW_PARALLEL_MULTI_SPLIT", "MW_PARALLEL_MULTI_SPLIT_SUPPORT_RESIZE",
        // Copied from MW_MULTI_SPLIT earlier in <clinit> (before this patch runs), so set here too. pad8test18 showed
        // MW_MULTI_SPLIT true but still two apps: SystemUI's SplitDragPolicy offers the third app's drop targets only
        // with MW_DND_MULTI_SPLIT_DROP_TARGET.
        "MW_MULTI_SPLIT_STASH", "MW_PARALLEL_MULTI_SPLIT_STASH", "MW_NATURAL_SWITCHING_MULTI_SPLIT",
        "MW_NATURAL_SWITCHING_FLEXIBLE_MULTI_SPLIT", "MW_DND_MULTI_SPLIT_DROP_TARGET",
        // 2026-12-12 (Tab S8 Ultra owner: no portrait with the USB port up): One UI's DisplayRotation reads this flag
        // in place of config_allowAllRotations (an RRO with that config set changed nothing, pad8test29).
        "FW_ALLOW_ALL_ROTATION",
    };
    // "= !z63": false on a tablet.
    static final String[] OFF = { "MW_SPLIT_TRANSPARENT_NAVIGATION_BAR" };
    // "= z63 && IS_SHELL_TRANSITION_ENABLED": copied from that field.
    static final String[][] COPY = { { "MW_MULTI_SPLIT_SHELL_TRANSITION", "IS_SHELL_TRANSITION_ENABLED" } };

    static ImmutableFieldReference f(String n) { return new ImmutableFieldReference(CLS, n, "Z"); }

    public static void main(String[] a) throws Exception {
        DexFile dex = DexFileFactory.loadDexFile(new File(a[0]), Opcodes.forDexVersion(39));
        Set<String> have = new HashSet<>();
        boolean found = false;
        List<ClassDef> out = new ArrayList<>();
        for (ClassDef c : dex.getClasses()) {
            if (!c.getType().equals(CLS)) { out.add(c); continue; }
            found = true;
            for (Field fd : c.getStaticFields()) have.add(fd.getName());
            List<String> need = new ArrayList<>(Arrays.asList(ON));
            need.addAll(Arrays.asList(OFF));
            for (String[] p : COPY) { need.add(p[0]); need.add(p[1]); }
            need.add("MW_MULTI_SPLIT");
            for (String n : need) if (!have.contains(n)) throw new IllegalStateException("CoreRune has no field " + n);
            List<Method> methods = new ArrayList<>();
            int patched = 0;
            for (Method m : c.getMethods()) {
                if (!m.getName().equals("<clinit>")) { methods.add(m); continue; }
                MutableMethodImplementation impl = new MutableMethodImplementation(m.getImplementation());
                if (impl.getRegisterCount() < 2) throw new IllegalStateException("<clinit> has under 2 registers");
                List<BuilderInstruction> ins = impl.getInstructions();
                for (int i = ins.size() - 1; i >= 0; i--) {
                    if (ins.get(i).getOpcode() != Opcode.RETURN_VOID) continue;
                    List<BuilderInstruction> add = new ArrayList<>();
                    Label skip = impl.newLabelForIndex(i);
                    add.add(new BuilderInstruction21c(Opcode.CONST_STRING, 0, new ImmutableStringReference("ro.build.characteristics")));
                    add.add(new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0,
                        new ImmutableMethodReference("Landroid/os/SystemProperties;", "get", List.of("Ljava/lang/String;"), "Ljava/lang/String;")));
                    add.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
                    add.add(new BuilderInstruction21c(Opcode.CONST_STRING, 1, new ImmutableStringReference("tablet")));
                    add.add(new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 0, 1, 0, 0, 0,
                        new ImmutableMethodReference("Ljava/lang/String;", "contains", List.of("Ljava/lang/CharSequence;"), "Z")));
                    add.add(new BuilderInstruction11x(Opcode.MOVE_RESULT, 0));
                    int ifAt = add.size();
                    add.add(null); // if-eqz v0, skip: placed below, once the label is known
                    add.add(new BuilderInstruction11n(Opcode.CONST_4, 0, 1));
                    for (String n : ON) add.add(new BuilderInstruction21c(Opcode.SPUT_BOOLEAN, 0, f(n)));
                    add.add(new BuilderInstruction11n(Opcode.CONST_4, 0, 0));
                    for (String n : OFF) add.add(new BuilderInstruction21c(Opcode.SPUT_BOOLEAN, 0, f(n)));
                    for (String[] p : COPY) {
                        add.add(new BuilderInstruction21c(Opcode.SGET_BOOLEAN, 0, f(p[1])));
                        add.add(new BuilderInstruction21c(Opcode.SPUT_BOOLEAN, 0, f(p[0])));
                    }
                    // Insert in order before the return-void; the label stays on the return-void.
                    for (int k = 0; k < add.size(); k++) {
                        if (k == ifAt) continue;
                        impl.addInstruction(i + (k < ifAt ? k : k - 1), add.get(k));
                    }
                    impl.addInstruction(i + ifAt, new BuilderInstruction21t(Opcode.IF_EQZ, 0, skip));
                    patched++;
                }
                if (patched == 0) throw new IllegalStateException("<clinit> has no return-void");
                methods.add(new ImmutableMethod(m.getDefiningClass(), m.getName(), m.getParameters(), m.getReturnType(),
                    m.getAccessFlags(), m.getAnnotations(), m.getHiddenApiRestrictions(), impl));
            }
            out.add(new ImmutableClassDef(c.getType(), c.getAccessFlags(), c.getSuperclass(), c.getInterfaces(),
                c.getSourceFile(), c.getAnnotations(), c.getStaticFields(), c.getInstanceFields(),
                filter(methods, true), filter(methods, false)));
            System.err.println("CoreRune.<clinit>: tablet multi-split flags set before " + patched + " return-void");
        }
        if (!found) System.exit(3);
        DexPool pool = new DexPool(dex.getOpcodes());
        for (ClassDef c : out) pool.internClass(c);
        pool.writeTo(new FileDataStore(new File(a[1])));
    }

    static List<Method> filter(List<Method> ms, boolean direct) {
        List<Method> r = new ArrayList<>();
        for (Method m : ms) {
            int fl = m.getAccessFlags();
            boolean d = (fl & (AccessFlags.STATIC.getValue() | AccessFlags.PRIVATE.getValue() | AccessFlags.CONSTRUCTOR.getValue())) != 0;
            if (d == direct) r.add(m);
        }
        return r;
    }
}
