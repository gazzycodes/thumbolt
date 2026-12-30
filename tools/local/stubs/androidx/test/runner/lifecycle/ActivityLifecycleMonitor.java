// Stand-in for the local test harness only; Google's own library is used on GitHub.
package androidx.test.runner.lifecycle;
public interface ActivityLifecycleMonitor { void addLifecycleCallback(ActivityLifecycleCallback c); void removeLifecycleCallback(ActivityLifecycleCallback c); Stage getLifecycleStageOf(android.app.Activity a); java.util.Collection<android.app.Activity> getActivitiesInStage(Stage s); }
