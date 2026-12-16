package org.tigris.subversion.subclipse.ui;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;
import org.tigris.subversion.clientadapter.Activator;
import org.tigris.subversion.clientadapter.ISVNClientWrapper;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;

/** Runs against the built client adapter without loading native libraries or a workbench. */
public class ClientSelectionTest {
  private static final ISVNClientAdapter CLIENT =
      (ISVNClientAdapter)
          Proxy.newProxyInstance(
              ClientSelectionTest.class.getClassLoader(),
              new Class<?>[] {ISVNClientAdapter.class},
              new InvocationHandler() {
                public Object invoke(Object proxy, Method method, Object[] args) {
                  throw new AssertionError("Unexpected SVN operation: " + method);
                }
              });

  private enum Kind implements ISVNClientWrapper {
    UNAVAILABLE, BAD_PROBE, BAD_CREATION, EMPTY, READY, UNUSED, FATAL, LEGACY;

    int calls;

    public boolean isAvailable() {
      if (this == BAD_PROBE) throw new NoClassDefFoundError("missing API");
      return this != UNAVAILABLE;
    }

    public ISVNClientAdapter getAdapter() {
      calls++;
      if (this == UNAVAILABLE || this == UNUSED) throw new AssertionError(name());
      if (this == BAD_CREATION) throw new UnsatisfiedLinkError("missing JNI");
      if (this == FATAL) throw new AssertionError("propagate");
      return this == EMPTY ? null : CLIENT;
    }

    public String getAdapterID() { return name(); }
    public String getVersionString() {
      if (this == LEGACY) return "1.8.10";
      if (this == READY) return "1.8.11";
      return null;
    }
    public String getLoadErrors() { return ""; }
    public String getDisplayName() { return name(); }
    public void setDisplayName(String name) {}
  }

  private static void check(boolean result, String message) {
    if (!result) throw new AssertionError(message);
  }

  public static void main(String[] args) throws Exception {
    Activator plugin = new Activator();
    // Substitute registry contents, not the production selection methods.
    Map<String, ISVNClientWrapper> providers = new LinkedHashMap<String, ISVNClientWrapper>();
    Field cache = Activator.class.getDeclaredField("wrappers");
    cache.setAccessible(true);
    cache.set(plugin, providers);
    check(plugin.getAnyClientAdapter() == null, "empty registry");
    providers.put("disabled", Kind.UNAVAILABLE);
    check(plugin.getAnyClientAdapter() == null, "all unavailable");
    providers.put("probe", Kind.BAD_PROBE);
    providers.put("javahl", Kind.BAD_CREATION);
    providers.put("empty", Kind.EMPTY);
    check(plugin.getAnyClientAdapter() == null, "all failed");
    providers.put("working", Kind.READY);
    providers.put("unused", Kind.UNUSED);
    check(plugin.getClientAdapter("missing") == null, "missing id");
    check(plugin.getClientWrapper("probe") == null, "probe failure");
    check(plugin.getClientAdapter("javahl") == null, "explicit id must not fall back");
    check(plugin.getClientAdapter(null) == CLIENT, "null id must use automatic selection");
    check(Kind.READY.calls == 1 && Kind.EMPTY.calls == 2, "stop at the first usable client");
    providers.put("fatal", Kind.FATAL);
    try {
      plugin.getClientAdapter("fatal");
      throw new AssertionError("unrelated error was swallowed");
    } catch (AssertionError e) {
      if (!"propagate".equals(e.getMessage())) throw e;
    }
    check(!Preferences.requiresPasswordStoreWorkaround(null), "missing JavaHL");
    check(!Preferences.requiresPasswordStoreWorkaround(Kind.EMPTY), "unknown version");
    check(Preferences.requiresPasswordStoreWorkaround(Kind.LEGACY), "JavaHL 1.8.10");
    check(!Preferences.requiresPasswordStoreWorkaround(Kind.READY), "JavaHL 1.8.11");
    System.out.println("Client selection checks passed.");
  }
}
