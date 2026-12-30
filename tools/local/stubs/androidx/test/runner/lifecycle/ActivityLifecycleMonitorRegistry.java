// Stand-in for the local test harness only; Google's own library is used on GitHub.
package androidx.test.runner.lifecycle;
public final class ActivityLifecycleMonitorRegistry { private static ActivityLifecycleMonitor m; public static ActivityLifecycleMonitor getInstance(){return m;} public static void registerInstance(ActivityLifecycleMonitor x){m=x;} }
