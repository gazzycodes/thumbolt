// Stand-in for the local test harness only; Google's own library is used on GitHub.
package androidx.test.internal.platform;
public interface ThreadChecker { void checkMainThread(); void checkNotMainThread(); }
