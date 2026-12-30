// Stand-in for the local test harness only; Google's own library is used on GitHub.
package androidx.test.platform.app;
import android.app.Instrumentation; import android.os.Bundle;
public final class InstrumentationRegistry { private static Instrumentation i; private static Bundle b = null;
 public static Instrumentation getInstrumentation(){ if(i==null) throw new IllegalStateException("none"); return i; } public static Bundle getArguments(){ return b; }
 public static void registerInstance(Instrumentation x, Bundle a){ i=x; b=a; } }
