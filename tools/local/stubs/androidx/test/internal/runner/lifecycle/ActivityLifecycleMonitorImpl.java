// Stand-in for the local test harness only; Google's own library is used on GitHub.
package androidx.test.internal.runner.lifecycle;
import androidx.test.runner.lifecycle.*; import android.app.Activity; import java.util.*;
public final class ActivityLifecycleMonitorImpl implements ActivityLifecycleMonitor { private final Map<Activity,Stage> m = new WeakHashMap<>(); private final List<ActivityLifecycleCallback> cs = new ArrayList<>(); public ActivityLifecycleMonitorImpl(){} public ActivityLifecycleMonitorImpl(boolean d){}
 public void addLifecycleCallback(ActivityLifecycleCallback c){cs.add(c);} public void removeLifecycleCallback(ActivityLifecycleCallback c){cs.remove(c);} public Stage getLifecycleStageOf(Activity a){return m.get(a);}
 public Collection<Activity> getActivitiesInStage(Stage s){ List<Activity> o=new ArrayList<>(); for(Map.Entry<Activity,Stage> e:m.entrySet()) if(e.getValue()==s) o.add(e.getKey()); return o; }
 public void signalLifecycleChange(Stage s, Activity a){ m.put(a,s); for(ActivityLifecycleCallback c:new ArrayList<>(cs)) c.onActivityLifecycleChanged(a,s);} }
