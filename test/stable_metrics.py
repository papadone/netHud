#!/usr/bin/env python3
"""Exercise the production static metric View with deterministic drawing coordinates.
JVM Android fixtures check layout properties, not device rendering/performance.
"""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JDK = Path(os.environ.get('NETHUD_JDK') or os.environ.get('JAVA_HOME') or Path(shutil.which('javac')).resolve().parents[1])


def method(source, signature):
    start = source.index('    ' + signature)
    i = source.index('{', start) + 1
    depth = 1
    while depth:
        depth += (source[i] == '{') - (source[i] == '}')
        i += 1
    return source[start:i]


s = (ROOT / 'src/com/nethud/app/DashboardView.java').read_text()
# Baseline hashes protect unrelated lifecycle, format/model wiring and UI cadence.
BASE_METHODS = {'private void updateLoadValues(': 'e5d57182084af82bcd252f2db57acc19fd5f4d030e3c58459f4fc0bcbcc28c5c', 'private void applyScreenState()': '8cb92d943887e013891a58c47b6967471cf614eb390cf4da62334d489f3e3eea', 'public void onHostPause()': '097edd5d674015ef262e93aff83b42a5a3d4d2e3f8df224cba057f5a9ce869d3', 'public void onHostResume()': '1328412c7bfbc8d2417ae42f0995522cd35df08e1eb342f1cc577b345cc084ab', 'protected void onDetachedFromWindow()': 'e2dd062b3e36a6f41aa6035fd37519b928222bbd5165d08109fc0c3d8ad52034'}
for signature, digest in BASE_METHODS.items():
    assert hashlib.sha256(method(s, signature).encode()).hexdigest() == digest, signature
    print('PASS unchanged baseline method: ' + signature, flush=True)
for removed in ['AnimatedNumberView', 'NumberTransition', 'setCounterAnimations', 'hostResumed', '.setValue(']:
    assert removed not in s
for removed in ['AnimatedNumberView.java', 'NumberTransition.java']:
    assert not (ROOT / 'src/com/nethud/app' / removed).exists()
assert not (ROOT / 'test/animated_numbers.py').exists()
assert not (ROOT / 'test/NumberTransitionSuite.java').exists()
section = method(s, 'private View createStateSection()')
assert section.count('dp(16)') == 2 and section.count('valueHeight));') == 2 and section.count('dp(12)') == 2
assert 'setLargeKpiTextSizes(34.5f, 16.1f, 4)' in section
assert 'pingNowValue.setGravity(Gravity.START | Gravity.CENTER_VERTICAL)' in section
assert 'section.setMinimumHeight(dp(88))' in section
assert 'iconParams.rightMargin = dp(7)' in section
assert 'valueRow.addView(\n                latencyWarnIcon' in section
assert section.index('valueRow.addView(\n                latencyWarnIcon') < section.index('valueRow.addView(\n                pingNowValue')
speed_cell = method(s, 'private LinearLayout createSpeedCell(')
assert 'setLargeKpiTextSizes(31.5f, 14.7f, 5)' in speed_cell
assert 'Typeface.BOLD' in speed_cell and 'Typeface.BOLD' in section
assert s.count('.setLargeKpiTextSizes(') == 2  # one speed factory, one top response
assert 'getFontSpacing()' in speed_cell and 'getFontSpacing()' in section
assert 'dp(48)' not in method(s, 'private View createSpeedSection()')
assert 'responseSubstatus.setTextColor(secondary)' in section
assert 'responseSubstatus.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 9)' in section
assert 'responseSubstatus.setTypeface(Typeface.DEFAULT)' in section
assert 'pingNowValue = metricValueText(responseSuffix())' in section
assert 'lp(0, LayoutParams.MATCH_PARENT, 1)' in section
assert '" GB/s"' in method(s, 'private TextView speedValueText(int color)')
assert '" Gb/s"' in method(s, 'private TextView speedValueText(int color)')
assert 'metricValueText(responseSuffix())' in method(s, 'private View createPingSection()')
for signature in ['private TextView addLoadRow(', 'private TextView addStatCell(', 'private TextView addMetricCell(']:
    body = method(s, signature)
    assert 'TextView value = metricValueText(' in body
    assert 'LayoutParams.WRAP_CONTENT' not in body, signature
assert 'loadCoreValue = metricValueText("%")' in s
for name in ['stat_p50', 'stat_p95', 'stat_jitter']:
    after = s[s.index('text(R.string.' + name + ')'):]
    assert 'responseSuffix()' in after[:140]
print('PASS KPI sizes, paired 16/valueHeight/12 rows, typography, all other metric slots', flush=True)

locales = []
for folder, language, title, caption in [
    ('values', 'en', 'NETWORK RESPONSE', 'Last HTTPS probe'),
    ('values-ru', 'ru', 'ОТКЛИК СЕТИ', 'Последняя HTTPS-проба'),
]:
    strings = {e.attrib['name']: e.text for e in ET.parse(ROOT / 'res' / folder / 'strings.xml').getroot() if e.tag == 'string'}
    assert strings['network_response_title'] == title
    assert strings['network_response_substatus'] == caption
    locales.append([language, strings['response_ms'], strings['load_rate_value'], strings['response_loss']])
    print('PASS retained KPI localization: ' + language, flush=True)

stubs = {
'android/content/Context.java': 'package android.content; public class Context {}',
'android/graphics/Typeface.java': 'package android.graphics; public class Typeface {public static final int BOLD=1;public static final Typeface MONOSPACE=new Typeface();}',
'android/util/Log.java': 'package android.util; public class Log {public static int warnings;public static int w(String tag,String message){warnings++;return 0;}}',
'android/text/TextPaint.java': '''package android.text; public class TextPaint {
 public float size=12;public int color,style;public int[] drawableState;public android.graphics.Typeface family;
 public float getTextSize(){return size;}public void setTextSize(float s){size=s;}
 public void set(TextPaint p){size=p.size;color=p.color;style=p.style;family=p.family;}
 public float measureText(String s){return measureText(s,0,s.length());}
 public float measureText(String s,int a,int b){return (b-a)*size*.6f;}
 public void setColor(int c){color=c;}}
''',
'android/widget/TextView.java': '''package android.widget;import android.content.Context;import android.graphics.*;import android.text.TextPaint;
public class TextView {
 public int width=200,padLeft=3,padRight=5,scrollX,scrollY,color,invalidates;public String value="";
 final TextPaint paint=new TextPaint();public TextView(Context c){onTextChanged("",0,0,0);}
 public void setTypeface(Typeface t){paint.family=t;}public void setTypeface(Typeface t,int style){paint.family=t;paint.style=style;}
 public void setTextSize(float s){paint.size=s;}public void setIncludeFontPadding(boolean b){}public void setSingleLine(boolean b){}
 public void setText(String s){int old=value.length();value=s;onTextChanged(s,0,old,s.length());}
 public String getText(){return value;}protected void onTextChanged(CharSequence t,int a,int b,int c){}
 protected void onMeasure(int w,int h){}protected void onDraw(Canvas c){}
 public TextPaint getPaint(){return paint;}public int getCompoundPaddingLeft(){return padLeft;}
 public int getCompoundPaddingRight(){return padRight;}public int getWidth(){return width;}public int getHeight(){return 100;}
 public int getCurrentTextColor(){return color;}public int[] getDrawableState(){return null;}
 public int getBaseline(){return 20;}public int getScrollX(){return scrollX;}public int getScrollY(){return scrollY;}
 public void invalidate(){invalidates++;}}
''',
'android/graphics/Canvas.java': '''package android.graphics;import java.util.*;import android.text.TextPaint;
public class Canvas {
 public static class Draw {public String text;public float x,y,end,scale,size,visibleLeft,visibleRight;public int color,style;public android.graphics.Typeface family;
 Draw(String t,float x,float y,float end,float scale,TextPaint paint){this.text=t;this.x=x;this.y=y;this.end=end;this.scale=scale;this.color=paint.color;size=paint.size;style=paint.style;family=paint.family;}}
 public final List<Draw> draws=new ArrayList<>();final List<float[]> stack=new ArrayList<>();float tx,ty,sx=1,sy=1,clipLeft=-1e30f,clipRight=1e30f;
 public int save(){stack.add(new float[]{tx,ty,sx,sy,clipLeft,clipRight});return stack.size();}
 public void restoreToCount(int n){while(stack.size()>=n){float[] s=stack.remove(stack.size()-1);tx=s[0];ty=s[1];sx=s[2];sy=s[3];clipLeft=s[4];clipRight=s[5];}}
 public void translate(float x,float y){tx+=x*sx;ty+=y*sy;}public void scale(float x,float y){sx*=x;sy*=y;}
 public boolean clipRect(float l,float t,float r,float b){clipLeft=Math.max(clipLeft,tx+l*sx);clipRight=Math.min(clipRight,tx+r*sx);return clipLeft<clipRight;}
 public void drawText(String t,int a,int b,float x,float y,TextPaint p){Draw d=new Draw(t.substring(a,b),tx+x*sx,ty+y*sy,tx+(x+p.measureText(t,a,b))*sx,sx,p);d.visibleLeft=Math.max(d.x,clipLeft);d.visibleRight=Math.min(d.end,clipRight);draws.add(d);}}
''',
'com/nethud/app/StableMetricsSuite.java': r'''package com.nethud.app;
import android.content.Context;import android.graphics.Canvas;import java.util.*;
public final class StableMetricsSuite {
 static int checks;static final List<String> examples=new ArrayList<>();
 static void ok(boolean b,String label){checks++;if(!b)throw new AssertionError(label);}
 static void near(float a,float b,String label){ok(Math.abs(a-b)<.005f,label+" "+a+" != "+b);}
 static Canvas draw(StableMetricView v){Canvas c=new Canvas();c.translate(-v.scrollX,-v.scrollY);v.onDraw(c);return c;}
 static String suffix(String text,String[] units){String found="";for(String u:units)if(text.endsWith(u)&&u.length()>found.length())found=u;return found;}
 static void sequence(String name,String[] units,List<String> values,int width,float size,int color){
  StableMetricView v=new StableMetricView(new Context(),units);v.width=width;v.color=color;v.getPaint().size=size;v.onMeasure(width,30);
  Float unitX=null;float anchor=0;boolean squeezed=false;int oldWidth=v.width;
  for(int iteration=0;iteration<2;iteration++){
   List<String> ordered=new ArrayList<>(values);if(iteration==1)Collections.reverse(ordered);
   for(String text:ordered){
    v.setText(text);String unit=suffix(text,units);Canvas c=draw(v);
    ok(v.getText().equals(text),name+" accessibility exact text");ok(v.width==oldWidth,name+" fixed slot width");
    ok(c.draws.size()==(unit.isEmpty()?1:2),name+" unit hidden for LOSS/UNKNOWN");
    Canvas.Draw number=c.draws.get(0);
    ok(number.text.equals(text.substring(0,text.length()-unit.length())),name+" every numeric/status character retained");
    if(!unit.isEmpty()){
     Canvas.Draw u=c.draws.get(1);ok(u.text.equals(unit),name+" exact suffix");
     if(unitX==null){unitX=u.x;anchor=u.x;}else near(u.x,unitX,name+" stable suffix x both directions");
     near(number.end,u.x,name+" number right-aligned at reserved unit boundary");
     ok(u.scale<=1&&u.scale>0,name+" unit fits");
    }else if(unitX!=null){near(number.end,anchor,name+" status stays in numerical slot");}
    else if(units.length==0){near(number.end,v.width-v.padRight,name+" unitless value right aligned");}
    for(Canvas.Draw d:c.draws){
     ok(d.x>=v.padLeft-.005&&d.end<=v.width-v.padRight+.005,name+" no clipping/overflow");
     ok(d.color==color,name+" live theme semantic color");near(d.y,20,name+" baseline unchanged");
     ok(d.scale>0&&d.scale<=1,name+" no number cap");
    }
    squeezed|=number.scale<1;
    v.scrollX=123;v.scrollY=7;Canvas scroll=draw(v);
    for(int i=0;i<c.draws.size();i++){near(c.draws.get(i).x,scroll.draws.get(i).x,name+" TextView scroll cannot move metric");near(c.draws.get(i).y,scroll.draws.get(i).y,name+" scroll baseline");}
    v.scrollX=0;v.scrollY=0;
    if(unitX!=null&&width==160&&size==12)examples.add(name+" | "+text+" | suffix x="+unitX+" | numeric right="+number.end);
   }
  }
  if(width<=72)ok(squeezed,name+" narrow slots exercise fitting, without limiting digits");
  int before=v.invalidates;draw(v);draw(v);ok(before==v.invalidates,name+" draw never schedules additional frames");
 }


 static int kpiChecks,overflowCases;
 static void largeKpi(String name,String[] units,List<String> values,int width,float numberSp,float unitSp,float fontScale,int color){
  int beforeChecks=checks;int slots=numberSp==34.5f?4:5;
  StableMetricView v=new StableMetricView(new Context(),units);
  v.width=width;v.color=color;v.setTypeface(android.graphics.Typeface.MONOSPACE,android.graphics.Typeface.BOLD);
  v.setLargeKpiTextSizes(numberSp,unitSp,slots);v.getPaint().size=numberSp*fontScale;
  int frames=v.invalidates;float cell=v.getPaint().measureText("0");
  for(String raw:values){
   v.setText(raw);String unit=suffix(raw,units);String number=raw.substring(0,raw.length()-unit.length());
   boolean numeric=number.matches("[0-9]+(?:\\.[0-9]+)?");int zeros=numeric?Math.max(0,slots-number.length()):0;
   String expected=number.length()>slots?"OVER":"0".repeat(zeros)+number;
   Canvas c=draw(v);ok(v.getText().equals(raw),name+" raw accessible text retained");
   ok(c.draws.size()==expected.length()+(unit.isEmpty()?0:1),name+" individual fixed positions");
   for(int i=0;i<expected.length();i++){
    Canvas.Draw d=c.draws.get(i);near(d.x,v.padLeft+i*cell,name+" stable cell "+i);
    ok(d.text.equals(expected.substring(i,i+1)),name+" expected character "+expected);
    near(d.size,numberSp*fontScale,name+" specified number size");
    int dim=((Math.round((color>>>24)*.18f))<<24)|(color&0xffffff);
    ok(d.color==(i<zeros?dim:color),name+" padding alpha 18%, actual digits bright");
   }
   float boundary=width-v.padRight;
   if(!unit.isEmpty()){
    Canvas.Draw u=c.draws.get(c.draws.size()-1);near(u.end,width-v.padRight,name+" unit right fixed");
    near(u.size,unitSp*fontScale,name+" specified unit size");ok(u.color==color,name+" unit original color");
    ok(u.text.equals(unit),name+" exact unit");boundary=u.x;
   }
   if(v.padLeft+slots*cell>boundary+.005){overflowCases++;ok(android.util.Log.warnings>0,name+" width reported");}
   for(int i=0;i<expected.length();i++)ok(c.draws.get(i).visibleRight<=c.draws.get(i).visibleLeft||c.draws.get(i).visibleRight<=boundary+.005,name+" visible number cannot paint over unit");
   for(Canvas.Draw d:c.draws){near(d.y,20,name+" same baseline");near(d.scale,1,name+" no squeezing");ok(d.family==android.graphics.Typeface.MONOSPACE&&d.style==android.graphics.Typeface.BOLD,name+" preserved face/style");}
   v.scrollX=123;v.scrollY=7;Canvas scroll=draw(v);v.scrollX=0;v.scrollY=0;
   for(int i=0;i<c.draws.size();i++){near(c.draws.get(i).x,scroll.draws.get(i).x,name+" scroll invariant x");near(c.draws.get(i).y,scroll.draws.get(i).y,name+" baseline invariant");}
  }
  ok(v.invalidates==frames,name+" no animation frames");
  kpiChecks+=checks-beforeChecks;
 }
 static void rate(double value,boolean bits,String expected){ok(expected.equals(Format.largeRate(value,bits)),"rate "+value+" bits="+bits+" expected="+expected+" got="+Format.largeRate(value,bits));}
 static void formatting(){
  rate(0,false,"0 B/s");rate(123,false,"123 B/s");rate(999.49,false,"999 B/s");rate(999.5,false,"1 KB/s");
  rate(Math.nextDown(999.5),false,"999 B/s");rate(Math.nextUp(999.5),false,"1 KB/s");
  rate(1000,false,"1 KB/s");rate(123000,false,"123 KB/s");rate(98700,false,"98.7 KB/s");
  rate(999949,false,"999.9 KB/s");rate(999950,false,"1 MB/s");rate(Math.nextDown(999950d),false,"999.9 KB/s");
  rate(999950000,false,"1 GB/s");rate(999949999,false,"999.9 MB/s");
  rate(999700000,false,"999.7 MB/s");rate(312500000,true,"2.5 Gb/s");rate(125,true,"1 Kb/s");rate(1,true,"8 b/s");
  rate(124.9375,true,"1 Kb/s");rate(Math.nextDown(124.9375),true,"999 b/s");
  rate(125000,true,"1 Mb/s");rate(125000000,true,"1 Gb/s");
  rate(99999000000000d,false,"99999 GB/s");rate(99999100000000d,false,"OVER GB/s");
  rate(Double.MAX_VALUE,false,"OVER GB/s");rate(Double.MAX_VALUE,true,"OVER Gb/s");
  rate(Double.NaN,false,"--");rate(-1,false,"--");rate(Double.POSITIVE_INFINITY,false,"OVER");
  for(int scale=0;scale<3;scale++){
   double factor=Math.pow(1000,scale);double edge=(scale==0?999.5:999.95)*factor;
   for(boolean bits:new boolean[]{false,true}){
    double bps=edge/(bits?8:1);String next=new String[]{" KB/s"," MB/s"," GB/s"}[scale];
    if(bits)next=next.replace("B/s","b/s");rate(bps,bits,"1"+next);
   }
  }
  // Old formatter output remains unchanged for HUD/graphs/other callers.
  ok(Format.rate(1000000000,Format.STYLE_FULL).equals("1000.00 MB/s"),"legacy full");
  ok(Format.rate(1000000000,Format.STYLE_COMPACT).equals("1.0G"),"legacy compact");
  System.out.println("PASS decimal scales, carry rounding, bits conversion, special/OVER and legacy formatting");
 }
 public static void main(String[] args){
  formatting();
  String[][] localeData=LOCALE_DATA;
  double[] rates={0,9,10,99,100,999,1000,9900,10000,999999,1000000,10000000,1e12,1e18,Double.POSITIVE_INFINITY};
  for(String[] data:localeData){Locale locale=new Locale(data[0]);String responseUnit=String.format(locale,data[1],0L).substring(1);
   String perMinute=String.format(locale,data[2],0d).substring(1);
   List<String> latency=new ArrayList<>();for(long n:new long[]{0,9,10,99,100,999,1000,Long.MAX_VALUE})latency.add(String.format(locale,data[1],n));
   latency.add(data[3]);latency.add("--");latency.add(String.format(locale,data[1],42L));
   List<String> speed=new ArrayList<>();for(double n:rates)speed.add(Format.rate(n,Format.STYLE_FULL));speed.add("LOSS");speed.add("--");speed.add(Format.rate(1234567,Format.STYLE_FULL));
   List<String> cpu=Arrays.asList("0%","9%","10%","99%","100%","999%","0.1%","9.9%","10.0%","99.9%","100.0%","9223372036854775807.9%","--","1%");
   List<String> poll=new ArrayList<>();for(double n:new double[]{0,9,10,99,100,999,1e18,1e120})poll.add(String.format(locale,data[2],n));poll.add("--");
   List<String> counts=Arrays.asList("0","9","10","99","100","9223372036854775807","--");
   List<String> durations=new ArrayList<>();for(long n:new long[]{0,59000,60000,5999000,6000000,Long.MAX_VALUE})durations.add(Format.duration(n));durations.add("--");

   List<String> digitalSpeed=new ArrayList<>();for(double n:rates)for(boolean bits:new boolean[]{false,true})digitalSpeed.add(Format.largeRate(n,bits));digitalSpeed.addAll(Arrays.asList("123 KB/s","98.7 KB/s","999.7 MB/s","2.5 Gb/s","LOSS","--","OVER"));
   for(AppTheme theme:new AppTheme[]{Themes.DARK,Themes.LIGHT,Themes.AMOLED})for(int width:new int[]{70,120,160,240})for(float scale:new float[]{1,1.3f,2,3}){
    largeKpi(data[0]+"/RX",new String[]{" B/s"," KB/s"," MB/s"," GB/s"," b/s"," Kb/s"," Mb/s"," Gb/s"},digitalSpeed,width,31.5f,14.7f,scale,theme.rx);
    largeKpi(data[0]+"/TX",new String[]{" B/s"," KB/s"," MB/s"," GB/s"," b/s"," Kb/s"," Mb/s"," Gb/s"},digitalSpeed,width,31.5f,14.7f,scale,theme.tx);
    largeKpi(data[0]+"/response",new String[]{responseUnit},latency,width,34.5f,16.1f,scale,theme.semanticWarning);
   }
   for(AppTheme theme:new AppTheme[]{Themes.DARK,Themes.LIGHT,Themes.AMOLED})for(int width:new int[]{32,72,160,320})for(float size:new float[]{9,12,21,23,42}){
    String group=data[0]+"/"+Integer.toHexString(theme.background)+"/"+width+"/"+size;
    sequence(group+"/rateRx",new String[]{" B/s"," KB/s"," MB/s"},speed,width,size,theme.rx);
    sequence(group+"/rateTx",new String[]{" B/s"," KB/s"," MB/s"},speed,width,size,theme.tx);
    for(String name:new String[]{"pingNowValue","latencyBigValue","pingP50Value","pingP95Value","pingJitterValue"})sequence(group+"/"+name,new String[]{responseUnit},latency,width,size,theme.semanticWarning);
    sequence(group+"/CPU process SoC core threads",new String[]{"%"},cpu,width,size,theme.textPrimary);
    sequence(group+"/poll cycles HTTPS",new String[]{perMinute},poll,width,size,theme.textPrimary);
    sequence(group+"/episode counts",new String[]{},counts,width,size,theme.danger);
    sequence(group+"/window duration",new String[]{},durations,width,size,theme.textPrimary);
   }
  }
  sequence("unbounded digit count",new String[]{" ms"},Arrays.asList("1 ms","1"+"0".repeat(200)+" ms","--","1 ms"),32,12,Themes.DARK.textPrimary);
  largeKpi("alpha color",new String[]{" B/s"},Arrays.asList("0 B/s","1 B/s","--","OVER"),200,31.5f,14.7f,1,0x80123456);
  // Typography changes invalidate cached widths through Android's measure pass.
  StableMetricView v=new StableMetricView(new Context()," ms");v.setText("99 ms");draw(v);v.getPaint().size=24;v.onMeasure(200,40);
  Canvas resized=draw(v);near(resized.draws.get(1).x,200-5-v.getPaint().measureText(" ms"),"remeasure after font change");

  // Show explicit width budgets using fixture .6em glyph metrics, not Android device measurements.
  for(String sample:new String[]{"00123 KB/s","999.7 MB/s","002.5 Gb/s"}){
   String u=suffix(sample,new String[]{" B/s"," KB/s"," MB/s"," Gb/s"});
   float required=(sample.length()-u.length())*31.5f*.6f+u.length()*14.7f*.6f;
   System.out.println("WIDTH_MODEL speed | "+sample+" | required="+required+"dp at fontScale=1; display minimum="+(2*required+63)+"dp");
  }
  for(String line:examples)System.out.println("COORD "+line);
  System.out.println("Large KPI checks="+kpiChecks+" modeled overflow cases="+overflowCases+"; every glyph retained at scale=1");
  System.out.println("Stable metric coordinate checks="+checks+" failures=0");
 }
}
'''
}
stubs['com/nethud/app/StableMetricsSuite.java'] = stubs['com/nethud/app/StableMetricsSuite.java'].replace(
    'LOCALE_DATA', 'new String[][]{' + ','.join('{' + ','.join(json.dumps(s, ensure_ascii=False) for s in row) + '}' for row in locales) + '}')
with tempfile.TemporaryDirectory(prefix='nethud-stable-metrics-') as tmp:
    work = Path(tmp)
    files = []
    for name, text in stubs.items():
        p = work / name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text)
        files.append(p)
    files += [ROOT / 'src/com/nethud/app' / (name + '.java') for name in ['StableMetricView', 'AppTheme', 'Themes', 'Format', 'NetSnapshot', 'QualityClassifier', 'ChannelStateClassifier']]
    subprocess.run([str(JDK / 'bin/javac'), '--release', '11', '-encoding', 'UTF-8', '-d', str(work / 'classes'), *map(str, files)], check=True)
    subprocess.run([str(JDK / 'bin/java'), '-cp', str(work / 'classes'), 'com.nethud.app.StableMetricsSuite'], check=True, timeout=60)
