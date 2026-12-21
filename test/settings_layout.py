"""Exercise production page packers with measured-height fixtures; no Android renderer."""
import os
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root / 'src/com/nethud/app/DashboardView.java').read_text()
sheet = (root / 'src/com/nethud/app/UpdateSheetHost.java').read_text()
release = (root / 'variants/release/src/com/nethud/app/UpdateActivity.java').read_text()
dev = (root / 'variants/development/src/com/nethud/app/UpdateActivity.java').read_text()
assert 'settingsScroll = settingsContent;' in source
assert 'wrapInScroll' not in source and 'restoreSettingsOffset' not in source
content = source.split('private void createSettingsContent()', 1)[1].split('private void layoutSettingsPages()', 1)[0]
assert 'UpdateBridge.section(owner)' not in content
assert 'version.setOnClickListener(v -> UpdateBridge.open(owner))' in source
assert 'header.addView(updateBanner' in source
assert 'updateBanner.setMaxWidth(dp(100))' in source
assert 'footer.setOnClickListener(v -> UpdateBridge.open(owner))' in source
assert 'FooterVersionPlan.select(fullVersion, shortVersion' in source
assert 'Предыдущая страница' in source and 'Следующая страница' in source
for text in (sheet, release, dev):
    assert 'ScrollView' not in text
assert 'UpdateSheetHost' in text or 'class UpdateSheetHost' in text
assert 'notePages' in sheet and 'TextPagePlan.pack' in sheet
assert 'UpdateCore.install(this)' in release and 'confirmInstall' in release
assert 'UpdateCore.install' not in dev
assert 'DevInstallReport.read(app, russian)' in dev
assert 'WeakReference<UpdateActivity>' in dev
assert 'reportPage = Math.min(reportPage, pages.size() - 1)' in dev
assert 'if (page == 3) { automatic(); return; }' in release
assert 'setOnSizeChanged' in sheet and 'insets.getSystemWindowInsetBottom()' in sheet
assert 'UpdateActionPlan.release' in release and 'DevUpdateActionPlan.choose' in dev
for variant in ('development', 'release'):
    bridge = (root / f'variants/{variant}/src/com/nethud/app/UpdateBridge.java').read_text()
    assert 'section(' not in bridge

fixture = r'''
package com.nethud.app;
import java.util.*;
public class UiPageSuite {
  static void check(boolean ok) { if (!ok) throw new AssertionError(); }
  public static void main(String[] args) {
    int cases=0;
    int[] base={24,92,8,24,80,8,48,180,8,24,96,8,24,80};
    for (String locale: new String[]{"RU","EN"})
    for (String variant: new String[]{"DEV","Release"})
    for (int height: new int[]{320,568,800,1024})
    for (int width: new int[]{280,360,720})
    for (float scale: new float[]{1f,1.3f,2f}) {
      int available=height-32-30-16;
      int[] measured=new int[base.length];
      for(int i=0;i<base.length;i++) {
        int widthExtra=width<360 && i%3==0 ? 6 : 0;
        int localeExtra="RU".equals(locale) && i%4==0 ? 2 : 0;
        int variantExtra="DEV".equals(variant) && i%5==0 ? 1 : 0;
        measured[i]=Math.max(1,Math.round((base[i]+widthExtra+localeExtra+variantExtra)*scale));
      }
      // Large grouped controls are split at child boundaries by DashboardView.
      ArrayList<Integer> rows=new ArrayList<>();
      for(int h:measured) {
        if(h>available-38) { int part=h/3;rows.add(part);rows.add(part);rows.add(h-2*part); }
        else rows.add(h);
      }
      int[] heights=rows.stream().mapToInt(Integer::intValue).toArray();
      int total=rows.stream().mapToInt(Integer::intValue).sum();
      if(total>available)available-=38;
      int[][] pages=SettingsPagePlan.pack(heights, available);
      int next=0;
      for(int[] page:pages) {
        check(page[0]==next && page[1]>page[0]);
        int sum=0;for(int i=page[0];i<page[1];i++) sum+=heights[i];
        check(sum<=available);next=page[1];
      }
      check(next==heights.length);
      if(height==320)check(pages.length>1);
      if(height==800 && width==360 && scale==1f)check(pages.length==1);
      cases++;
    }
    for(int lines:new int[]{1,10,200,1000}) {
      int[] top=new int[lines], bottom=new int[lines];
      for(int i=0;i<lines;i++){top[i]=i*28;bottom[i]=(i+1)*28;}
      int[][] pages=TextPagePlan.pack(top,bottom,112);
      int next=0;
      for(int[] page:pages){check(page[0]==next);check(page[1]-page[0]<=4);next=page[1];}
      check(next==lines);
    }
    int[][] oversized=SettingsPagePlan.pack(new int[]{10,320,12},new boolean[]{false,false,false},100);
    check(oversized.length==3 && oversized[1][0]==1 && oversized[1][1]==2);
    check(SettingsPagePlan.pack(new int[]{40,60},0).length==2);
    int[][] caption=SettingsPagePlan.pack(new int[]{60,25,40},new boolean[]{false,true,false},90);
    check(caption.length==2 && caption[0][1]==1 && caption[1][0]==1);
    check("↻ 0.6.6".equals(FooterVersionPlan.select("↻ Версия 0.6.6","↻ 0.6.6",84,78)));
    check("↻ Версия 0.6.6".equals(FooterVersionPlan.select("↻ Версия 0.6.6","↻ 0.6.6",84,110)));
    for(int rootHeight:new int[]{320,568,800})
    for(int inset:new int[]{0,24,48}) {
      int budget=SheetPagePlan.textBudget(rootHeight,8,16+inset,14,48,64,12,48,96,96,12);
      check(budget>=48);
      if(rootHeight==320)check(budget<=rootHeight-8-16-inset-14-48-64-12);
    }
    for(String locale:new String[]{"RU","EN"})
    for(String variant:new String[]{"DEV","Release"})
    for(int width:new int[]{280,320,720})
    for(float scale:new float[]{1.3f,2f}) {
      int lineHeight=Math.round(17*scale);
      int lines=(int)Math.ceil(("RU".equals(locale)?900.0:720.0)*scale/(width-32));
      if("DEV".equals(variant))lines+=4;
      int budget=SheetPagePlan.textBudget(320,8,40,14,Math.round(24*scale),
              Math.round(32*scale),12,48,96,96,12);
      int[] tops=new int[lines], bottoms=new int[lines];
      for(int i=0;i<lines;i++){tops[i]=i*lineHeight;bottoms[i]=(i+1)*lineHeight;}
      int[][] segments=TextPagePlan.pack(tops,bottoms,budget);
      int next=0;
      for(int[] segment:segments){check(segment[0]==next && segment[1]>next);
        check(bottoms[segment[1]-1]-tops[segment[0]]<=budget);next=segment[1];}
      check(next==lines);
    }
    check(UpdateActionPlan.release("idle",false,true)==UpdateActionPlan.Action.CHECK);
    check(UpdateActionPlan.release("available",true,true)==UpdateActionPlan.Action.DOWNLOAD);
    check(UpdateActionPlan.release("cancelled",true,true)==UpdateActionPlan.Action.DOWNLOAD);
    check(UpdateActionPlan.release("error",true,true)==UpdateActionPlan.Action.DOWNLOAD);
    check(UpdateActionPlan.release("downloading",true,false)==UpdateActionPlan.Action.CANCEL);
    check(UpdateActionPlan.release("ready",true,true)==UpdateActionPlan.Action.INSTALL);
    check(UpdateActionPlan.release("install_failed",true,true)==UpdateActionPlan.Action.INSTALL);
    check(UpdateActionPlan.release("permission",true,true)==UpdateActionPlan.Action.NONE);
    check(UpdateActionPlan.release("awaiting_user",true,true)==UpdateActionPlan.Action.NONE);
    check(UpdateActionPlan.release("ready",true,false)==UpdateActionPlan.Action.NONE);
    check(DevUpdateActionPlan.choose("idle")==DevUpdateActionPlan.Action.CHECK);
    check(DevUpdateActionPlan.choose("available")==DevUpdateActionPlan.Action.DOWNLOAD);
    check(DevUpdateActionPlan.choose("downloading")==DevUpdateActionPlan.Action.CANCEL);
    check(DevUpdateActionPlan.choose("ready")==DevUpdateActionPlan.Action.FINISH);
    System.out.println(cases+" RU/EN × DEV/Release × window/font fixtures and long notes: PASS (JVM measured-height model)");
  }
}
'''
with tempfile.TemporaryDirectory() as work:
    path = Path(work) / 'UiPageSuite.java'
    path.write_text(fixture)
    jdk = Path(os.environ.get('NETHUD_JDK') or os.environ.get('JAVA_HOME') or '/usr') / 'bin'
    subprocess.run([jdk / 'javac', '--release', '11', '-d', work,
                    root / 'src/com/nethud/app/SettingsPagePlan.java',
                    root / 'src/com/nethud/app/TextPagePlan.java',
                    root / 'src/com/nethud/app/SheetPagePlan.java',
                    root / 'src/com/nethud/app/FooterVersionPlan.java',
                    root / 'src/com/nethud/app/UpdateActionPlan.java',
                    root / 'variants/development/src/com/nethud/app/DevUpdateActionPlan.java', path], check=True)
    subprocess.run([jdk / 'java', '-cp', work, 'com.nethud.app.UiPageSuite'], check=True)
