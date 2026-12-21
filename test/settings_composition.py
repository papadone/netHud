"""Run production settings layout decisions on a minimal JVM view-tree model."""
import os
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root / 'src/com/nethud/app/DashboardView.java').read_text()


def method(signature):
    start = source.index('    private ' + signature)
    end = source.index('{', start) + 1
    depth = 1
    while depth:
        depth += (source[end] == '{') - (source[end] == '}')
        end += 1
    return source[start:end]


# The page owns its outer inset. Individual rows and the full-width overlay must
# not add that inset again; controls may still use local inter-item spacing.
for signature in ('LinearLayout iconRow(', 'View createHudColorRow()', 'View createSettingsFooter()'):
    assert '.setPadding(' not in method(signature), signature
assert 'setPadding(0, settingsGap(), 0, 0)' in method('TextView sectionCaption(')
panels = source.split('void installPanels() {', 1)[1].split('private GradientDrawable', 1)[0]
assert 'overlayParams.topMargin = getPaddingTop() + headerRow.getLayoutParams().height;' in panels
assert all(token not in panels for token in ('leftMargin', 'rightMargin', 'addOnLayoutChangeListener'))

fixture = """
import java.util.*;
class Layout {
    static class View { View() {} View(Object owner) {} }
    static class TextView extends View {
        void setText(String s){} void setTextColor(int c){} void setTextSize(int s){}
        void setPadding(int a,int b,int c,int d){}
        void setOnClickListener(java.util.function.Consumer<View> action){}
    }

    static class LayoutParams { static int MATCH_PARENT=-1, WRAP_CONTENT=-2; }
    static class LinearLayout extends View {
        static class LayoutParams { int bottomMargin; }
        int left, right;
        void setPadding(int l,int t,int r,int b){left=l;right=r;}
        void setBaselineAligned(boolean aligned){}
        List<View> children=new ArrayList<>();
        void addView(View child, LayoutParams... p){children.add(child);}
        int getChildCount() {return children.size();}
        View getChildAt(int index) {return children.get(index);}
        void addOnLayoutChangeListener(Change cb) {}
        void post(Runnable cb) {}
        boolean contains(View child){
            for(View view:children){
                if(view==child || view instanceof LinearLayout && ((LinearLayout)view).contains(child))return true;
            }
            return false;
        }
    }
    static class R {static class string {static int hud_section,charts_section,sensors_section,interface_section,update_section;}}
    View settingsFooter;
    View settingsColumns;
    boolean settingsWide;
    int settingsPage, settingsPageSticky, settingsLayoutHeight, settingsLayoutWidth;
    ArrayList<View> settingsItems = new ArrayList<>();
    void layoutSettingsPages() {}
    interface Change { void onChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob); }
    static class Gravity {static int TOP;}
    static class Configuration {int screenWidthDp,screenHeightDp;float fontScale;}
    static final int SETTINGS_SIDE_DP = SIDE;
    int settingsColumnWidthDp;
    Configuration c=new Configuration();
    Layout getResources(){return this;} Configuration getConfiguration(){return c;}
    String text(int id){return "";} int dp(int value){return value;}
    Object owner=this;
    int accent;
    TextView textView(){return new TextView();}
    LinearLayout settingsContent=new LinearLayout();
    LinearLayout row(int gravity){return col();} LinearLayout col(){return new LinearLayout();}
    LinearLayout.LayoutParams lp(int... dimensions){return new LinearLayout.LayoutParams();}
    View sectionCaption(String title){return new View();}
    View settingsDivider(){return new View();}
    List<View> sections=new ArrayList<>();
    View section(){View v=new View(); sections.add(v); return v;}
    FACTORIES
    METHODS
    public static void main(String[] args) {
        int cases=0;
        for(int w:new int[]{280,320,360,411,600,720,840,1200})
        for(int h:new int[]{320,568,640,800,1024})
        for(float scale:new float[]{0.85f,1f,1.3f,1.5f,2f}){
            Layout l=new Layout(); l.c.screenWidthDp=w; l.c.screenHeightDp=h; l.c.fontScale=scale;
            l.createSettingsContent();
            if(l.sections.size()!=7)throw new AssertionError("missing sections");
            for(View section:l.sections)if(!l.settingsContent.contains(section))throw new AssertionError("unreachable");
            if(l.settingsFooter!=l.sections.get(6) || l.settingsItems.contains(l.settingsFooter))throw new AssertionError("detached footer");
            if(l.settingsContent.getChildAt(l.settingsContent.getChildCount()-1)!=l.settingsFooter)throw new AssertionError("footer order");
            for(int i=0;i<6;i++)if(Collections.frequency(l.settingsItems,l.sections.get(i))!=1)throw new AssertionError("missing/duplicate section");
            boolean wide=l.settingsContent.children.get(0) instanceof LinearLayout;
            if(l.settingsWide!=wide)throw new AssertionError("wrong layout");
            if(wide && w/2 < 350*scale)throw new AssertionError("insufficient column width");
            if(w>=720 && scale<=1 && !wide)throw new AssertionError("unused width");
            if((h<720 || w<380 || scale>1) && l.settingsGap()>3)throw new AssertionError("spacing");
            if(l.settingsContent.left!=14 || l.settingsContent.right!=14)throw new AssertionError("outer margins");
            if(l.settingsColumnWidthDp!=(w-28)/(wide?2:1))throw new AssertionError("available width");
            cases++;
        }
        System.out.println(cases+" window/font configurations: section reachability, column split and spacing. JVM model only.");
    }
}
"""
names = ['createSettingsHudSection','createSettingsChartsSection','createHudColorRow','createHudPage',
         'createSettingsSensorsSection','createSettingsInterfaceSection','createSettingsFooter']
fixture = fixture.replace("= SIDE;", "= " + source.split("SETTINGS_SIDE_DP = ")[1].split(";")[0] + ";")
fixture = fixture.replace('FACTORIES', '\n'.join('View '+name+'(){return section();}' for name in names))
fixture = fixture.replace('METHODS', method('int settingsGap()') + method('void createSettingsContent()'))
with tempfile.TemporaryDirectory() as work:
    path = Path(work) / 'Layout.java'
    path.write_text(fixture)
    jdk = os.environ.get('NETHUD_JDK') or os.environ.get('JAVA_HOME')
    subprocess.run([Path(jdk) / 'bin/java' if jdk else 'java', path], check=True)
