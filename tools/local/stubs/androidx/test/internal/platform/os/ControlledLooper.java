// Stand-in for the local test harness only; Google's own library is used on GitHub.
package androidx.test.internal.platform.os;
public interface ControlledLooper { void drainMainThreadUntilIdle(); void simulateWindowFocus(android.view.View v); boolean areDrawCallbacksSupported(); }
