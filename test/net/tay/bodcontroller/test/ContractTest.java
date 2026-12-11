package net.tay.bodcontroller.test;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static net.tay.bodcontroller.test.T.check;

/**
 * Checks the built mod against the exact jars installed in the Prism instance (Minecraft,
 * NeoForge, FAUNA Engine, Book of Dragons, Controlify), without launching the game:
 *
 * <ul>
 *   <li>every method/field/class the mod uses exists with that exact signature (no
 *       NoSuchMethodError / NoClassDefFoundError at runtime);</li>
 *   <li>every mixin target method and injection point exists, so no hook silently fails to apply;</li>
 *   <li>the facts about FAUNA / Controlify the design depends on are still true in these versions.</li>
 * </ul>
 *
 * Re-run after updating Book of Dragons / FAUNA / Controlify: a failing check names what changed.
 */
public final class ContractTest {
    private static final String OUR_PACKAGE = "net/tay/bodcontroller/";
    private static URLClassLoader classpath;
    private static final Map<String, ClassNode> CACHE = new HashMap<>();

    private ContractTest() {
    }

    // ---------------------------------------------------------------- plumbing

    private static URLClassLoader cp() throws IOException {
        if (classpath == null) {
            List<URL> urls = new ArrayList<>();
            for (String part : System.getProperty("contract.cp").split(File.pathSeparator)) {
                if (!part.isEmpty()) {
                    urls.add(new File(part).toURI().toURL());
                }
            }
            urls.add(0, new File(System.getProperty("contract.modjar")).toURI().toURL());
            classpath = new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getPlatformClassLoader());
        }
        return classpath;
    }

    /** Loads a class file by internal name from the mod jar, the game classpath or the JDK. */
    static ClassNode node(String internalName) throws IOException {
        if (CACHE.containsKey(internalName)) {
            return CACHE.get(internalName);
        }
        ClassNode result = null;
        InputStream in = cp().getResourceAsStream(internalName + ".class");
        if (in == null) {
            in = ClassLoader.getSystemResourceAsStream(internalName + ".class");
        }
        if (in != null) {
            try (InputStream stream = in) {
                result = new ClassNode();
                new ClassReader(stream).accept(result, ClassReader.SKIP_FRAMES);
            }
        }
        CACHE.put(internalName, result);
        return result;
    }

    static ClassNode require(String internalName) throws IOException {
        ClassNode n = node(internalName);
        check(n != null, "class missing from the installed jars: " + internalName.replace('/', '.'));
        return n;
    }

    static MethodNode method(ClassNode cls, String name, String desc) {
        for (MethodNode m : cls.methods) {
            if (m.name.equals(name) && (desc == null || m.desc.equals(desc))) {
                return m;
            }
        }
        return null;
    }

    static boolean hasMethod(String owner, String name, String desc) throws IOException {
        ClassNode cls = node(owner);
        if (cls == null) {
            return false;
        }
        if (method(cls, name, desc) != null) {
            return true;
        }
        if (cls.superName != null && hasMethod(cls.superName, name, desc)) {
            return true;
        }
        for (String itf : cls.interfaces) {
            if (hasMethod(itf, name, desc)) {
                return true;
            }
        }
        return false;
    }

    static boolean hasField(String owner, String name, String desc) throws IOException {
        ClassNode cls = node(owner);
        if (cls == null) {
            return false;
        }
        for (FieldNode f : cls.fields) {
            if (f.name.equals(name) && f.desc.equals(desc)) {
                return true;
            }
        }
        if (cls.superName != null && hasField(cls.superName, name, desc)) {
            return true;
        }
        for (String itf : cls.interfaces) {
            if (hasField(itf, name, desc)) {
                return true;
            }
        }
        return false;
    }

    static int countInvokes(MethodNode m, String owner, String name, String desc) {
        int count = 0;
        for (AbstractInsnNode insn : m.instructions) {
            if (insn instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name)
                    && call.desc.equals(desc)) {
                count++;
            }
        }
        return count;
    }

    static List<ClassNode> modClasses() throws IOException {
        List<ClassNode> out = new ArrayList<>();
        try (ZipFile zip = new ZipFile(System.getProperty("contract.modjar"))) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (e.getName().endsWith(".class")) {
                    try (InputStream in = zip.getInputStream(e)) {
                        ClassNode n = new ClassNode();
                        new ClassReader(in).accept(n, ClassReader.SKIP_FRAMES);
                        out.add(n);
                    }
                }
            }
        }
        return out;
    }

    static String modFile(String path) throws IOException {
        try (ZipFile zip = new ZipFile(System.getProperty("contract.modjar"))) {
            ZipEntry e = zip.getEntry(path);
            check(e != null, "missing from the mod jar: " + path);
            try (InputStream in = zip.getInputStream(e)) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
    }

    static Object annotationValue(AnnotationNode a, String key) {
        if (a.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < a.values.size(); i += 2) {
            if (key.equals(a.values.get(i))) {
                return a.values.get(i + 1);
            }
        }
        return null;
    }

    static List<AnnotationNode> annotations(List<AnnotationNode> visible, List<AnnotationNode> invisible) {
        List<AnnotationNode> out = new ArrayList<>();
        if (visible != null) out.addAll(visible);
        if (invisible != null) out.addAll(invisible);
        return out;
    }

    // ---------------------------------------------------------------- tests

    /** Every member the mod touches outside itself exists with that exact descriptor. */
    public static void testEveryReferenceResolvesAgainstInstalledJars() throws IOException {
        List<String> missing = new ArrayList<>();
        for (ClassNode cls : modClasses()) {
            boolean mixin = cls.name.startsWith(OUR_PACKAGE + "mixin/");
            for (MethodNode m : cls.methods) {
                for (AbstractInsnNode insn : m.instructions) {
                    if (insn instanceof MethodInsnNode call && !call.owner.startsWith(OUR_PACKAGE)
                            && !call.owner.startsWith("[")) {
                        if (!hasMethod(call.owner, call.name, call.desc)) {
                            missing.add(cls.name + " -> " + call.owner + "." + call.name + call.desc);
                        }
                    } else if (insn instanceof FieldInsnNode field && !field.owner.startsWith(OUR_PACKAGE)) {
                        if (!hasField(field.owner, field.name, field.desc)) {
                            missing.add(cls.name + " -> " + field.owner + "." + field.name + " " + field.desc);
                        }
                    } else if (insn instanceof TypeInsnNode type && !type.desc.startsWith("[")
                            && !type.desc.startsWith(OUR_PACKAGE)) {
                        if (node(type.desc) == null) {
                            missing.add(cls.name + " -> class " + type.desc);
                        }
                    }
                }
            }
            if (!mixin && cls.superName != null && node(cls.superName) == null) {
                missing.add(cls.name + " extends missing " + cls.superName);
            }
        }
        check(missing.isEmpty(), "unresolved references:\n          " + String.join("\n          ", missing));
    }

    /** Mixins listed in the config exist and every injection target/point exists in the jars. */
    public static void testEveryMixinInjectionPointExists() throws IOException {
        String json = modFile("bod_controller_companion.mixins.json");
        Matcher plugin = Pattern.compile("\"plugin\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        check(plugin.find(), "mixin plugin declared");
        require(plugin.group(1).replace('.', '/'));
        Matcher list = Pattern.compile("\"client\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(json);
        check(list.find(), "client mixin list");
        List<String> problems = new ArrayList<>();
        int injectors = 0;
        for (String raw : list.group(1).split(",")) {
            String simple = raw.trim().replace("\"", "");
            if (simple.isEmpty()) continue;
            ClassNode mixin = node("net/tay/bodcontroller/mixin/" + simple);
            if (mixin == null) {
                problems.add("listed mixin class missing: " + simple);
                continue;
            }
            List<String> targets = new ArrayList<>();
            for (AnnotationNode a : annotations(mixin.visibleAnnotations, mixin.invisibleAnnotations)) {
                if (!a.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) continue;
                Object value = annotationValue(a, "value");
                if (value instanceof List<?> types) {
                    for (Object t : types) targets.add(((Type) t).getInternalName());
                }
                Object names = annotationValue(a, "targets");
                if (names instanceof List<?> strings) {
                    for (Object s : strings) targets.add(((String) s).replace('.', '/'));
                }
            }
            if (targets.isEmpty()) {
                problems.add(simple + ": no @Mixin target");
            }
            for (String targetName : targets) {
                ClassNode target = node(targetName);
                if (target == null) {
                    problems.add(simple + ": target class missing " + targetName);
                    continue;
                }
                for (MethodNode handler : mixin.methods) {
                    for (AnnotationNode a : annotations(handler.visibleAnnotations, handler.invisibleAnnotations)) {
                        if (!a.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/")) continue;
                        injectors++;
                        @SuppressWarnings("unchecked")
                        List<String> methods = (List<String>) annotationValue(a, "method");
                        Object atRaw = annotationValue(a, "at");
                        AnnotationNode at = atRaw instanceof List<?> l ? (AnnotationNode) l.get(0) : (AnnotationNode) atRaw;
                        String point = at == null ? null : (String) annotationValue(at, "value");
                        String invokeTarget = at == null ? null : (String) annotationValue(at, "target");
                        for (String spec : methods) {
                            String name = spec.contains("(") ? spec.substring(0, spec.indexOf('(')) : spec;
                            String desc = spec.contains("(") ? spec.substring(spec.indexOf('(')) : null;
                            MethodNode targetMethod = method(target, name, desc);
                            if (targetMethod == null) {
                                problems.add(simple + "." + handler.name + ": " + targetName + "." + spec + " not found");
                                continue;
                            }
                            if ("INVOKE".equals(point) && invokeTarget != null) {
                                Matcher m = Pattern.compile("L([^;]+);([^(]+)(\\(.*)").matcher(invokeTarget);
                                if (!m.matches() || countInvokes(targetMethod, m.group(1), m.group(2), m.group(3)) == 0) {
                                    problems.add(simple + "." + handler.name + ": no call to " + invokeTarget
                                            + " inside " + targetName + "." + spec);
                                }
                            }
                        }
                    }
                }
            }
        }
        check(injectors >= 4, "expected at least 4 injectors, found " + injectors);
        check(problems.isEmpty(), "mixin problems:\n          " + String.join("\n          ", problems));
    }

    /** Our replay point is vanilla's single player.turn call inside turnPlayer. */
    public static void testVanillaTurnPlayerCallsPlayerTurnOnce() throws IOException {
        ClassNode mh = require("net/minecraft/client/MouseHandler");
        MethodNode turnPlayer = method(mh, "turnPlayer", "(D)V");
        check(turnPlayer != null, "MouseHandler.turnPlayer(double) exists");
        check(countInvokes(turnPlayer, "net/minecraft/client/player/LocalPlayer", "turn", "(DD)V") == 1,
                "turnPlayer calls player.turn exactly once");
        MethodNode ham = method(mh, "handleAccumulatedMovement", "()V");
        check(ham != null && countInvokes(ham, "net/minecraft/client/MouseHandler", "turnPlayer", "(D)V") == 1,
                "handleAccumulatedMovement calls turnPlayer");
    }

    /** Controlify turns the player with exactly one player.turn call in processPlayerLook. */
    public static void testControlifyLookIsOnePlayerTurnCall() throws IOException {
        ClassNode h = require("dev/isxander/controlify/ingame/InGameInputHandler");
        MethodNode look = method(h, "processPlayerLook", "(F)V");
        check(look != null, "InGameInputHandler.processPlayerLook(float) exists");
        check(countInvokes(look, "net/minecraft/client/player/LocalPlayer", "turn", "(DD)V") == 1,
                "processPlayerLook calls player.turn exactly once");
    }

    /** ...and that runs right BEFORE handleAccumulatedMovement in the same frame (no added lag). */
    public static void testControlifyLooksBeforeMouseHandlerSameFrame() throws IOException {
        ClassNode mixin = require("dev/isxander/controlify/mixins/core/MinecraftMixin");
        boolean found = false;
        for (MethodNode m : mixin.methods) {
            for (AnnotationNode a : annotations(m.visibleAnnotations, m.invisibleAnnotations)) {
                if (!a.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;")) continue;
                Object atRaw = annotationValue(a, "at");
                AnnotationNode at = atRaw instanceof List<?> l ? (AnnotationNode) l.get(0) : (AnnotationNode) atRaw;
                if (at != null && "Lnet/minecraft/client/MouseHandler;handleAccumulatedMovement()V"
                        .equals(annotationValue(at, "target"))) {
                    check(annotationValue(at, "shift") == null, "Controlify look must run BEFORE (no shift)");
                    boolean callsLook = false;
                    for (AbstractInsnNode insn : m.instructions) {
                        if (insn instanceof InvokeDynamicInsnNode indy) {
                            for (Object arg : indy.bsmArgs) {
                                if (arg instanceof org.objectweb.asm.Handle handle
                                        && handle.getOwner().equals(mixin.name)) {
                                    MethodNode lambda = method(mixin, handle.getName(), handle.getDesc());
                                    if (lambda != null && countInvokes(lambda,
                                            "dev/isxander/controlify/ingame/InGameInputHandler",
                                            "processPlayerLook", "(F)V") > 0) {
                                        callsLook = true;
                                    }
                                }
                            }
                        }
                        if (insn instanceof MethodInsnNode call && call.name.equals("processPlayerLook")) {
                            callsLook = true;
                        }
                    }
                    found |= callsLook;
                }
            }
        }
        check(found, "Controlify calls processPlayerLook from runTick before handleAccumulatedMovement");
    }

    /** FAUNA still steers from a HEAD/RETURN pair on turnPlayer (the window we replay into). */
    public static void testFaunaSteersFromTurnPlayerHeadAndReturn() throws IOException {
        ClassNode mixin = require("net/magister/liberanimalium/mixin/MouseHandlerMixin");
        boolean head = false;
        boolean ret = false;
        for (MethodNode m : mixin.methods) {
            for (AnnotationNode a : annotations(m.visibleAnnotations, m.invisibleAnnotations)) {
                if (!a.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;")) continue;
                @SuppressWarnings("unchecked")
                List<String> methods = (List<String>) annotationValue(a, "method");
                if (methods == null || !methods.get(0).startsWith("turnPlayer")) continue;
                Object atRaw = annotationValue(a, "at");
                AnnotationNode at = atRaw instanceof List<?> l ? (AnnotationNode) l.get(0) : (AnnotationNode) atRaw;
                String value = (String) annotationValue(at, "value");
                head |= "HEAD".equals(value);
                ret |= "RETURN".equals(value);
            }
        }
        check(head && ret, "FAUNA MouseHandlerMixin injects turnPlayer HEAD and RETURN (head=" + head + ", return=" + ret + ")");
        MethodNode onReturn = method(mixin, "onTurnReturn", null);
        check(onReturn != null && countInvokes(onReturn,
                        "net/magister/liberanimalium/chassis/component/FaunaFlightRotationComponent",
                        "changeFlightLook", "(DDDD)V") == 1,
                "FAUNA's RETURN hook feeds flight through changeFlightLook");
    }

    /** Why the boost key is mirrored, and why dragon sprint must NOT follow player sprint. */
    public static void testFaunaFlightKeysFacts() throws IOException {
        ClassNode events = require("net/magister/liberanimalium/ride/client/RideClientEvents");
        MethodNode held = method(events, "heldKeys", null);
        check(held != null, "RideClientEvents.heldKeys exists");
        boolean jumpRead = false;
        boolean brake = false;
        boolean sprintKeyRead = false;
        for (AbstractInsnNode insn : held.instructions) {
            if (insn instanceof FieldInsnNode f && f.name.equals("keyJump")) jumpRead = true;
            if (insn instanceof MethodInsnNode c && c.name.equals("sprint")
                    && c.owner.endsWith("RideKeys$Bound")) sprintKeyRead = true;
            if (insn instanceof TypeInsnNode t && t.getOpcode() == Opcodes.NEW
                    && t.desc.endsWith("ControlMessageBrake")) brake = true;
        }
        check(jumpRead, "boost reads keyJump (so the mod mirrors jump onto it)");
        check(sprintKeyRead && brake, "the dragon sprint key is the flight BRAKE in heldKeys");
        require("net/magister/liberanimalium/ride/client/RideClientEvents");
        check(method(events, "onKeyInput", "(IIII)V") != null, "FAUNA onKeyInput(int,int,int,int) to poll");
        ClassNode bod = require("net/magister/bookofdragons/client/event/ClientForgeEvents");
        check(method(bod, "onKeyInput", "(IIII)V") != null, "Book of Dragons onKeyInput(int,int,int,int) to poll");
    }

    /** Regression guard for the old bugs: the mod never presses sprint/brake or dismount itself. */
    public static void testModNeverFakesSprintBrakeOrDismount() throws IOException {
        List<String> bad = new ArrayList<>();
        for (ClassNode cls : modClasses()) {
            for (MethodNode m : cls.methods) {
                for (AbstractInsnNode insn : m.instructions) {
                    if (insn instanceof FieldInsnNode f) {
                        if (f.name.equals("keySprint") || f.name.equals("keyShift")
                                || f.name.equals("DRAGON_SPRINT_KEY") || f.name.equals("DRAGON_DISMOUNT_KEY")) {
                            bad.add(cls.name + "." + m.name + " touches " + f.name);
                        }
                    }
                    if (insn instanceof MethodInsnNode c && c.name.equals("setDown")
                            && !cls.name.endsWith("ControllerInput")) {
                        bad.add(cls.name + "." + m.name + " presses keys");
                    }
                }
                if (m.instructions.size() > 0) {
                    for (AbstractInsnNode insn : m.instructions) {
                        if (insn instanceof org.objectweb.asm.tree.LdcInsnNode ldc
                                && ("clickCount".equals(ldc.cst) || "DRAGON_SPRINT_KEY".equals(ldc.cst)
                                || "DRAGON_DISMOUNT_KEY".equals(ldc.cst))) {
                            bad.add(cls.name + "." + m.name + " reflects on " + ldc.cst);
                        }
                    }
                }
            }
        }
        check(bad.isEmpty(), "found:\n          " + String.join("\n          ", bad));
    }

    /** The settings screen only uses translation keys that exist. */
    public static void testLangHasEveryConfigKey() throws IOException {
        String lang = modFile("assets/bod_controller_companion/lang/en_us.json");
        String screen = Files.readString(Path.of(System.getProperty("contract.src"),
                "net/tay/bodcontroller/BodConfigScreen.java"));
        Matcher m = Pattern.compile("KEY \\+ \"([a-z_.]+)\"").matcher(screen);
        List<String> missing = new ArrayList<>();
        int count = 0;
        while (m.find()) {
            count++;
            String key = "bod_controller_companion.config." + m.group(1);
            if (!lang.contains("\"" + key + "\"")) missing.add(key);
        }
        check(count > 5, "found the screen's keys");
        check(missing.isEmpty(), "missing lang keys: " + missing);
        String toml = modFile("META-INF/neoforge.mods.toml");
        check(toml.contains("modId=\"bod_controller_companion\"") && toml.contains("version=\"2.0.1\""),
                "mods.toml id/version");
        check(toml.contains("config = \"bod_controller_companion.mixins.json\""), "mixin config registered");
    }
}
