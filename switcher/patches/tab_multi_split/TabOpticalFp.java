// Unofficial (2026-12-09, Tab S8 Ultra, One UI 9.5): the Galaxy Tab's in-display fingerprint sensor as optical.
//
// The S26 Ultra's framework.jar maps an in-display sensor (FingerprintManager.semGetSensorPosition() == 2) to
// FingerprintSensorProperties.TYPE_UDFPS_ULTRASONIC (2) in HidlFingerprintSensorConfig.mapHidlToAidlSensorConfiguration;
// the Tab's own One UI 8 framework maps it to TYPE_UDFPS_OPTICAL (3). As ultrasonic, services.jar skipped its optical
// setup (dumpsys fingerprint: "Optical, B : 0.0 / N : 0 / C : null"), so the mask over the sensor was drawn for 2 nits,
// the spot never lit up and enrollment failed with BAD_QUALITY. This patch stores 3 there, as the Tab's framework does.
// The jar is bound on a Galaxy Tab only; every Galaxy Tab with an in-display sensor has an optical one.
//
// Usage: java -cp smali-dexlib2.jar:guava.jar TabOpticalFp.java <in.dex> <out.dex>
// Exit 3 when <in.dex> does not define HidlFingerprintSensorConfig (nothing written).
import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22b;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22c;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;

import java.io.File;
import java.util.*;

public class TabOpticalFp {
    static final String CLS = "Landroid/hardware/fingerprint/HidlFingerprintSensorConfig;";
    static final String METHOD = "mapHidlToAidlSensorConfiguration";
    static final int ULTRASONIC = 2, OPTICAL = 3;

    public static void main(String[] a) throws Exception {
        DexFile dex = DexFileFactory.loadDexFile(new File(a[0]), Opcodes.forDexVersion(39));
        boolean found = false;
        List<ClassDef> out = new ArrayList<>();
        for (ClassDef c : dex.getClasses()) {
            if (!c.getType().equals(CLS)) { out.add(c); continue; }
            found = true;
            List<Method> methods = new ArrayList<>();
            int patched = 0;
            for (Method m : c.getMethods()) {
                if (!m.getName().equals(METHOD)) { methods.add(m); continue; }
                MutableMethodImplementation impl = new MutableMethodImplementation(m.getImplementation());
                List<BuilderInstruction> ins = impl.getInstructions();
                // The S26's code: "const/4 v2, 0x2; if-eq v1, v2, :pos2" ... ":pos2 iput-byte v2, p0, sensorType:B"; the
                // store is reached only from that branch, with v2 still 2. It becomes "add-int/lit8 v2, v2, 1" (the
                // branch's label stays on it) followed by the same store, so v2 = 3. The pos2 store is the one whose
                // register is compared with a literal 2 just before.
                List<Integer> at = new ArrayList<>();
                int two = -1;
                for (int i = 0; i < ins.size(); i++) {
                    BuilderInstruction x = ins.get(i);
                    if (x.getOpcode() == Opcode.CONST_4 && ((NarrowLiteralInstruction) x).getNarrowLiteral() == ULTRASONIC
                        && i + 1 < ins.size() && ins.get(i + 1).getOpcode() == Opcode.IF_EQ) two = ((OneRegisterInstruction) x).getRegisterA();
                    if (x.getOpcode() != Opcode.IPUT_BYTE || two < 0) continue;
                    FieldReference fr = (FieldReference) ((ReferenceInstruction) x).getReference();
                    if (fr.getName().equals("sensorType") && ((OneRegisterInstruction) x).getRegisterA() == two
                        && x.getLocation().getLabels().size() > 0) at.add(i);
                }
                if (at.size() != 1) throw new IllegalStateException(METHOD + ": " + at.size() + " ultrasonic sensorType stores, expected 1");
                int i = at.get(0);
                BuilderInstruction put = ins.get(i);
                if (i + 1 < ins.size() && ins.get(i + 1).getLocation().getLabels().size() > 0)
                    throw new IllegalStateException(METHOD + ": a branch targets the instruction after the store");
                FieldReference fr = (FieldReference) ((ReferenceInstruction) put).getReference();
                int reg = ((OneRegisterInstruction) put).getRegisterA(), obj = ((TwoRegisterInstruction) put).getRegisterB();
                impl.replaceInstruction(i, new BuilderInstruction22b(Opcode.ADD_INT_LIT8, reg, reg, OPTICAL - ULTRASONIC));
                impl.addInstruction(i + 1, new BuilderInstruction22c(Opcode.IPUT_BYTE, reg, obj, fr));
                patched++;
                methods.add(new ImmutableMethod(m.getDefiningClass(), m.getName(), m.getParameters(), m.getReturnType(),
                    m.getAccessFlags(), m.getAnnotations(), m.getHiddenApiRestrictions(), impl));
            }
            if (patched != 1) throw new IllegalStateException(CLS + " has no " + METHOD);
            out.add(new ImmutableClassDef(c.getType(), c.getAccessFlags(), c.getSuperclass(), c.getInterfaces(),
                c.getSourceFile(), c.getAnnotations(), c.getStaticFields(), c.getInstanceFields(),
                filter(methods, true), filter(methods, false)));
            System.err.println("HidlFingerprintSensorConfig: in-display sensor type ultrasonic (2) -> optical (3)");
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
