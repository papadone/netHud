"""Run production detach cleanup during a fixed-count ViewGroup traversal on the JVM."""
import os
from pathlib import Path
import subprocess
import tempfile

root = Path(os.environ.get("NETHUD_APP_SOURCE_ROOT", Path(__file__).resolve().parents[1]))
app = root / "src/com/nethud/app"
dashboard = (app / "DashboardView.java").read_text()
activity = (app / "MainActivity.java").read_text()


def method(source, signature):
    start = source.index(signature)
    end = source.index("{", start) + 1
    depth = 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[start:end]


# Model Android's indexed walk over the original child count. Removing a sibling
# compacts the live array, leaving a null slot within that original count.
fixture = """
public class Lifecycle {
    static class View {
        Runnable pending;
        boolean animating = true;
        int visits;
        void onDetachedFromWindow() { visits++; }
        View animate() { return this; }
        void cancel() { animating = false; }
        void removeCallbacks(Runnable callback) { if (pending == callback) pending = null; }
    }
    static class Host extends View {
        final View[] children = new View[16];
        int count;
        void add(View child) { children[count++] = child; }
        void removeView(View child) {
            for (int i = 0; i < count; i++) {
                if (children[i] == child) {
                    System.arraycopy(children, i+1, children, i, count-i-1);
                    children[--count] = null;
                    return;
                }
            }
        }
        void detachTree() {
            int original = count;
            for (int i = 0; i < original; i++) children[i].onDetachedFromWindow();
            for (int i = 0; i < original; i++) check(children[i].visits == 1);
        }
    }
    static class Handler {
        boolean cleared;
        void removeCallbacksAndMessages(Object token) { cleared = token == null; }
        void removeCallbacks(Object task) {}
    }
    static class Dashboard extends View {
        final Handler moveHandler = new Handler();
        Host diagSheetHost;
        Object heldDirection = new Object(), perfMonitor = new Object(), simSheetList;
        View settingsScroll, diagSheetScrim, savedDot, permWarnButton, diagSheet, permSheet, simSheet;
        final Runnable alignSettings = () -> {}, alignWarning = () -> {}, slideInDiagnostics = () -> {},
                slideInPermission = () -> {}, slideInSimulation = () -> {};
        boolean pulsing = true;
        void stopPermWarnPulse() { pulsing = false; }
        View panel(Runnable callback) {
            View v = new View();
            v.pending = callback;
            diagSheetHost.add(v);
            return v;
        }
        Dashboard(Host host, int mask) {
            diagSheetHost = host;
            host.add(this);
            settingsScroll = panel(SETTINGS_CALLBACK);
            diagSheetScrim = panel(null);
            if ((mask & 16) != 0) savedDot = new View();
            if ((mask & 1) != 0) diagSheet = panel(slideInDiagnostics);
            if ((mask & 2) != 0) permSheet = panel(slideInPermission);
            if ((mask & 4) != 0) simSheet = panel(slideInSimulation);
            if ((mask & 8) != 0) permWarnButton = panel(alignWarning);
        }
        METHODS
    }
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) {
        for (int mask = 31; mask >= 0; mask--) {
            Host old = new Host(), next = new Host();
            Dashboard previous = new Dashboard(old, mask);
            Dashboard replacement = new Dashboard(next, mask);
            old.detachTree();
            check(previous.moveHandler.cleared && previous.heldDirection == null && !previous.pulsing);
            if ((mask & 16) != 0) check(!previous.savedDot.animating);
            for (int i = 1; i < old.count; i++) {
                check(old.children[i].pending == null && !old.children[i].animating);
            }
            check(replacement.visits == 0 && !replacement.moveHandler.cleared);
            next.detachTree();
        }
    }
}
"""
cleanup = method(dashboard, "protected void onDetachedFromWindow()")
if "cancelPanelWork(" in cleanup:
    cleanup += method(dashboard, "private void cancelPanelWork(")
with tempfile.TemporaryDirectory() as work:
    java = Path(work) / "Lifecycle.java"
    java.write_text(fixture.replace("METHODS", cleanup).replace("SETTINGS_CALLBACK",
            "alignSettings" if "alignSettings" in dashboard else "null"))
    jdk = os.environ.get("NETHUD_JDK") or os.environ.get("JAVA_HOME")
    launcher = str(Path(jdk) / "bin/java") if jdk else "java"
    subprocess.run([launcher, str(java)], check=True)

# Check the production ownership and replacement path exercised by both selectors.
apply = method(activity, "private void applyUiConfig(")
for call in ("new FrameLayout(this)", "root.addView(next)", "next.installPanels()", "setContentView(root)"):
    assert call in apply
assert apply.index("next.installPanels()") < apply.index("setContentView(root)")
assert "android.R.id.content" not in dashboard
for setter in ("setUiTheme", "setUiLanguage"):
    assert "applyUiConfig(" in method(activity, "public void " + setter + "(")
assert "applyUiConfig(" in method(activity, "public void recreateUi()")
print("PASS: fixed-count detach of old and replacement trees, 32 panel/savedDot combinations and configuration wiring")

# Execute the actual capture/visibility path with counters at the rendering boundary.
capture = method(dashboard, "public void updateDashboard(").split("        updateNetworkStatus(")[0]
assert "updateLargeRates(" not in capture
capture += "        paints++; rendered = net;\n    }"
lazy_methods = [method(dashboard, name) for name in (
    "private void ensureMainContent()", "private void ensureSettingsContent()",
    "public void updateGraphs(")]
lazy_fixture = """
class LazyDashboard {
    static class NetLoadSnapshot { long windowMs = 10000; }
    static class NetSnapshot { static final NetSnapshot EMPTY = new NetSnapshot(); }
    static class NetHistorySnapshot {}
    static class Graph {
        int writes; NetHistorySnapshot history;
        void setHistory(NetHistorySnapshot value){ writes++; history=value; }
    }
    Graph speedGraph, pingGraph;
    NetSnapshot perfNet, rendered;
    NetLoadSnapshot perfForeground, perfBackground, perfForegroundMature, perfBackgroundMature;
    NetHistorySnapshot pendingHistory;
    Object bitsToggle, dashboardPage;
    boolean settingsOpen = true, settingsDragging;
    int mainBuilds, settingsBuilds, paints, injects;
    void createMainContent(){mainBuilds++; dashboardPage=new Object(); speedGraph=new Graph(); pingGraph=new Graph();}
    void createSettingsContent(){settingsBuilds++; bitsToggle=new Object();}
    void refreshSettings(){}
    void refreshSimInjectRow(){injects++;}
    METHODS
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        LazyDashboard d=new LazyDashboard();
        NetLoadSnapshot load=new NetLoadSnapshot();
        for(int cycle=0;cycle<4;cycle++){
            d.settingsOpen=true; d.settingsDragging=false;
            d.ensureSettingsContent(); d.ensureSettingsContent();
            int paints=d.paints, injects=d.injects;
            int writes=d.speedGraph==null?0:d.speedGraph.writes;
            NetSnapshot latest=null;NetHistorySnapshot history=null;
            for(int i=0;i<5;i++){
                latest=new NetSnapshot(); history=new NetHistorySnapshot();
                d.updateDashboard(latest,load,load); d.updateGraphs(history);
            }
            check(d.paints==paints && d.injects==injects && d.perfNet==latest);
            check(d.speedGraph==null || d.speedGraph.writes==writes);
            check(d.pendingHistory==history && d.perfForegroundMature==load);
            if(cycle%2==0)d.settingsOpen=false;else d.settingsDragging=true;
            d.ensureMainContent();
            check(d.rendered==latest && d.paints==paints+1 && d.pendingHistory==null);
            check(d.speedGraph.history==history && d.pingGraph.history==history);
            check(d.mainBuilds==1 && d.settingsBuilds==1);
        }
    }
}
"""
with tempfile.TemporaryDirectory() as work:
    java = Path(work) / "LazyDashboard.java"
    java.write_text(lazy_fixture.replace("METHODS", capture + "\n".join(lazy_methods)))
    subprocess.run([launcher, str(java)], check=True)
print("PASS: lazy pages allocated once, hidden snapshots retained, button/drag reveal renders latest state")
