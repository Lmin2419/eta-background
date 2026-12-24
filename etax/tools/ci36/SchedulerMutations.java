// Run with JDK 25 on the app debug/test runtime classpath (JUnit 4 and ASM).
// Mutants exist only in disposable class loaders. No production bytecode is written.
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.runner.JUnitCore;
import org.junit.runner.Result;
import org.objectweb.asm.*;
import static org.objectweb.asm.Opcodes.*;

class SchedulerMutations {
    static final String PKG = "io.github.mangi.eta.agent.scheduler.";
    static final String[] TARGETS = {"ScheduledTaskChains", "NotificationArrivals", "ScheduledTaskScheduleCalculator"};
    static final String[] TESTS = {"ScheduledTaskScheduleCalculatorTest", "ScheduledTaskEventsAndChainsTest"};
    record Site(String type, String method, int line, int index, int oldOp, int newOp) {}
    static final Map<Integer,Integer> CHANGES = Map.ofEntries(
        Map.entry(ICONST_0,ICONST_1), Map.entry(ICONST_1,ICONST_0), Map.entry(ICONST_2,ICONST_3),
        Map.entry(ICONST_3,ICONST_4), Map.entry(ICONST_4,ICONST_5), Map.entry(ICONST_5,ICONST_4),
        Map.entry(LCONST_0,LCONST_1), Map.entry(LCONST_1,LCONST_0),
        Map.entry(IADD,ISUB), Map.entry(ISUB,IADD), Map.entry(LADD,LSUB), Map.entry(LSUB,LADD),
        Map.entry(IF_ICMPLT,IF_ICMPLE), Map.entry(IF_ICMPLE,IF_ICMPLT),
        Map.entry(IF_ICMPGE,IF_ICMPGT), Map.entry(IF_ICMPGT,IF_ICMPGE),
        Map.entry(IFNULL,IFNONNULL), Map.entry(IFNONNULL,IFNULL),
        Map.entry(IFLT,IFLE), Map.entry(IFLE,IFLT), Map.entry(IFGE,IFGT), Map.entry(IFGT,IFGE));
    static byte[] rewrite(String type, Site selected, List<Site> sites) throws IOException {
        try (var input = SchedulerMutations.class.getResourceAsStream("/" + (PKG+type).replace('.','/') + ".class")) {
            ClassReader reader = new ClassReader(input);
            ClassWriter out = new ClassWriter(reader, 0);
            reader.accept(new ClassVisitor(ASM9, out) {
                int index;
                public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] failures) {
                    var next = super.visitMethod(access,name,desc,sig,failures);
                    if (name.startsWith("<") || name.endsWith("$default") || (access & ACC_SYNTHETIC)!=0) return next;
                    return new MethodVisitor(ASM9, next) {
                        int line;
                        public void visitLineNumber(int n, Label label) { line = n; super.visitLineNumber(n,label); }
                        int change(int op) {
                            Integer replacement = CHANGES.get(op);
                            if (replacement == null || line < 1 || name.equals("stepOf") && line==28) return op;
                            Site here = new Site(type,name,line,++index,op,replacement);
                            if (sites != null) sites.add(here);
                            return here.equals(selected) ? replacement : op;
                        }
                        public void visitInsn(int op) { super.visitInsn(change(op)); }
                        public void visitJumpInsn(int op, Label destination) { super.visitJumpInsn(change(op),destination); }
                    };
                }
            }, 0);
            return out.toByteArray();
        }
    }
    static class Sandbox extends ClassLoader {
        final Site site;
        Sandbox(Site site) { super(SchedulerMutations.class.getClassLoader()); this.site = site; }
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith(PKG)) return super.loadClass(name,resolve);
            Class<?> loaded = findLoadedClass(name);
            if (loaded==null) try (var in=getResourceAsStream(name.replace('.','/')+".class")) {
                if (in==null) throw new ClassNotFoundException(name);
                byte[] bytes=site!=null && name.equals(PKG+site.type()) ? rewrite(site.type(),site,null) : in.readAllBytes();
                loaded=defineClass(name,bytes,0,bytes.length);
            } catch(IOException ex) { throw new ClassNotFoundException(name,ex); }
            if(resolve) resolveClass(loaded);
            return loaded;
        }
    }
    static Result run(Site site) throws Exception {
        var loader = new Sandbox(site);
        var tests = new ArrayList<Class<?>>();
        for (String test : TESTS) tests.add(loader.loadClass(PKG + test));
        if (Boolean.getBoolean("edges")) tests.add(loader.loadClass(PKG + "SchedulerMutationEdgesTest"));
        return JUnitCore.runClasses(tests.toArray(new Class<?>[0]));
    }
    public static void main(String[] args) throws Exception {
        Result baseline=run(null);
        if (!baseline.wasSuccessful() || baseline.getRunCount() < 14) throw new AssertionError(baseline.getFailures());
        List<Site> sites=new ArrayList<>();
        for (String type : TARGETS) rewrite(type,null,sites);
        // Avoid moving loop counters backwards. Process one change per isolated loader.
        sites.removeIf(s -> s.oldOp()==IADD || s.oldOp()==LADD);
        System.out.println("candidates="+sites.size()+" tests="+baseline.getRunCount());
        int n=0;
        for(Site s : sites) {
            if (args.length>0 && ++n>Integer.parseInt(args[0])) break;
            if (args.length>1 && n<=Integer.parseInt(args[1])) continue;
            var task = new FutureTask<Result>(() -> run(s));
            Thread.ofPlatform().daemon().start(task);
            String status="inconclusive";
            try {
                var r=task.get(2,TimeUnit.SECONDS);
                if (r.getRunCount()==baseline.getRunCount()) {
                    if (r.wasSuccessful()) status="survived";
                    else if(r.getFailures().stream().anyMatch(f -> f.getException() instanceof AssertionError)) status="detected";
                    else status="error";
                }
            } catch(TimeoutException ex) {
                status="timeout";
                task.cancel(true);
            }
            System.out.printf("%s\t%s\t%d\t%d\t%d>%d\t%s%n",s.type(),s.method(),s.line(),s.index(),s.oldOp(),s.newOp(),status);
            // An interrupt cannot safely stop arbitrary loops. End the worker at the first timeout.
            if (status.equals("timeout")) System.exit(2);
        }
    }
}
