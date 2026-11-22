package com.termux.view;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import io.vtm.tile.WorkspaceSettingsStore;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

/** Production title spans rendered in the real AOSP toolbar-button layout without a phone. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="mdpi",application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeMenuRenderingTest {
    private static void systemMode(boolean light) {
        RuntimeEnvironment.setQualifiers((light?"notnight":"night")+"-mdpi");
        assertEquals(light?Configuration.UI_MODE_NIGHT_NO:Configuration.UI_MODE_NIGHT_YES,
            Resources.getSystem().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK);
    }

    private static int color(Context context,int attr) {
        TypedArray array=context.obtainStyledAttributes(new int[]{attr});
        try { return array.getColor(0,Color.MAGENTA); } finally { array.recycle(); }
    }

    private static int resource(Context context,String type,String name) {
        int id=context.getResources().getIdentifier(name,type,"android");
        assertNotEquals("Missing framework resource: "+type+"/"+name,0,id);return id;
    }

    private static File directory() throws Exception {
        File directory=new File(System.getProperty("vtm.nativeMenuReportDir","build/reports/native-menu"));
        Files.createDirectories(directory.toPath());return directory;
    }

    private static void save(Bitmap bitmap,File file) throws Exception {
        try(FileOutputStream stream=new FileOutputStream(file)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream));
        }
    }

    private static int difference(int a,int b) {
        return Math.max(Math.abs(Color.red(a)-Color.red(b)),
            Math.max(Math.abs(Color.green(a)-Color.green(b)),Math.abs(Color.blue(a)-Color.blue(b))));
    }

    private static int brightness(int color) { return Color.red(color)+Color.green(color)+Color.blue(color); }

    private static Bitmap raw(ImageSpan span,int scale,int paintColor) {
        Bitmap bitmap=Bitmap.createBitmap(24*scale,24*scale,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);canvas.scale(scale,scale);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(paintColor);
        span.draw(canvas,"\uFFFC",0,1,0,0,24,24,paint);return bitmap;
    }

    private static int[] pixels(Bitmap bitmap) {
        int[] pixels=new int[bitmap.getWidth()*bitmap.getHeight()];
        bitmap.getPixels(pixels,0,bitmap.getWidth(),0,0,bitmap.getWidth(),bitmap.getHeight());return pixels;
    }

    private static CharSequence legacyTitle(Context owner,ImageSpan current) {
        Drawable drawable=current.getDrawable().getConstantState().newDrawable(owner.getResources()).mutate();
        drawable.setBounds(current.getDrawable().getBounds());
        drawable.setTint(color(owner,android.R.attr.textColorPrimary));
        SpannableString title=new SpannableString("\uFFFC");
        title.setSpan(new ImageSpan(drawable,ImageSpan.ALIGN_BOTTOM),0,1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);return title;
    }

    @Test public void systemModeControlsIconsRegardlessOfAppSettingOrHostTheme() throws Exception {
        File directory=directory();JSONArray results=new JSONArray();List<String> failures=new ArrayList<>();
        WorkspaceSettingsStore settings=new WorkspaceSettingsStore(RuntimeEnvironment.getApplication());
        for(boolean light:new boolean[]{true,false}) {
            systemMode(light);
            Context menuContext=NativeMenuProbe.theme(RuntimeEnvironment.getApplication(),light,true);
            for(String appTheme:new String[]{"system","light","dark"}) {
                assertTrue(settings.getPreferences().edit().putString("theme",appTheme).commit());
                assertEquals(appTheme,settings.load().getTheme());
                for(boolean ownerLight:new boolean[]{true,false}) {
                    Context owner=NativeMenuProbe.theme(RuntimeEnvironment.getApplication(),ownerLight,false);
                    Menu menu=NativeMenuProbe.createMenu(owner);
                    try(ActivityController<Activity> activity=Robolectric.buildActivity(Activity.class).setup().visible()) {
                        for(MenuItem item:NativeMenuProbe.primary(menu)) {
                            ImageSpan span=NativeMenuProbe.span(item.getTitle());
                            assertTrue(span instanceof SystemMenuIconSpan);
                            String prefix="system-"+(light?"light":"dark")+"-app-"+appTheme+"-host-"+(ownerLight?"light":"dark")+"-"+item.getItemId();
                            for(String variant:new String[]{"production","legacy-owner-tint","plain-text","string","parcel"}) {
                                CharSequence title;
                                switch(variant) {
                                    case "legacy-owner-tint":title=legacyTitle(owner,span);break;
                                    case "plain-text":title=item.getContentDescription();break;
                                    case "string":title=item.getTitle().toString();break;
                                    case "parcel":title=NativeMenuProbe.parcel(item.getTitle());break;
                                    default:title=item.getTitle();
                                }
                                View button=LayoutInflater.from(menuContext).inflate(resource(menuContext,"layout","floating_popup_menu_button"),null);
                                TextView text=button.findViewById(resource(menuContext,"id","floating_toolbar_menu_item_text"));
                                button.findViewById(resource(menuContext,"id","floating_toolbar_menu_item_image")).setVisibility(View.GONE);
                                text.setEllipsize(null);text.setText(title);text.setPaddingRelative(0,0,0,0);
                                activity.get().setContentView(button);Shadows.shadowOf(Looper.getMainLooper()).idle();
                                int height=menuContext.getResources().getDimensionPixelSize(resource(menuContext,"dimen","floating_toolbar_height"));
                                button.measure(View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
                                int width=Math.max(1,button.getMeasuredWidth());button.layout(0,0,width,height);
                                Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
                                Canvas canvas=new Canvas(bitmap);canvas.drawColor(light?Color.WHITE:Color.BLACK);
                                canvas.drawColor(color(menuContext,android.R.attr.colorBackgroundFloating));
                                int background=bitmap.getPixel(0,0);button.draw(canvas);
                                int count=0,max=0,sample=background;
                                for(int pixel:pixels(bitmap)) {
                                    int delta=difference(pixel,background);
                                    if(delta>32)count++;
                                    if(delta>max) { max=delta;sample=pixel; }
                                }
                                String png=prefix+"-"+variant+".png";save(bitmap,new File(directory,png));
                                int direction=brightness(sample)-brightness(background);
                                JSONObject row=new JSONObject().put("systemLight",light).put("appTheme",appTheme)
                                    .put("hostLight",ownerLight).put("action",item.getContentDescription()).put("variant",variant)
                                    .put("png",png).put("visiblePixels",count).put("maxRgbDifference",max)
                                    .put("brightnessDelta",direction).put("spanCount",NativeMenuProbe.spanCount(title))
                                    .put("width",width).put("height",height).put("textBaseline",text.getBaseline())
                                    .put("background",String.format("#%08X",background)).put("ink",String.format("#%08X",sample));
                                results.put(row);
                                if(variant.equals("production") && (count==0 || (light?direction>=-100:direction<=100)))
                                    failures.add("System-mode color/contrast failed: "+prefix);
                                if(variant.equals("plain-text") && count==0)failures.add("Invalid blank text control: "+prefix);
                                bitmap.recycle();
                            }
                        }
                    }
                }
            }
        }
        int visible=0,legacyFailure=0,transportWithoutImages=0;
        for(int i=0;i<results.length();i++) {
            JSONObject row=results.getJSONObject(i);String variant=row.getString("variant");
            if(variant.equals("production") && row.getInt("visiblePixels")>0)visible++;
            if(variant.equals("legacy-owner-tint") && row.getInt("visiblePixels")==0)legacyFailure++;
            if((variant.equals("string") || variant.equals("parcel")) && row.getInt("spanCount")==0)transportWithoutImages++;
        }
        JSONObject findings=new JSONObject().put("productionVisible",visible).put("productionCases",36)
            .put("legacyLowContrast",legacyFailure).put("transportWithoutImages",transportWithoutImages)
            .put("colorSource","System Resources UI_MODE_NIGHT and framework DeviceDefault textColorPrimary; app settings, host theme and Paint.color are ignored.");
        JSONObject report=new JSONObject().put("api",34).put("graphics","NATIVE").put("findings",findings).put("results",results)
            .put("limitations","AOSP host rendering, not a MagicOS device run. ImageSpan loss during title transport remains a separate compatibility limitation.");
        Files.write(new File(directory,"results.json").toPath(),report.toString(2).getBytes(StandardCharsets.UTF_8));
        StringBuilder html=new StringBuilder("<!doctype html><meta charset=utf-8><title>System menu icon verification</title><style>table{border-collapse:collapse}td,th{padding:8px;border:1px solid #aaa}img{vertical-align:middle}.preview{width:192px}</style><h1>原生菜单：系统模式配色与图标验证</h1>");
        html.append("<p>正式图标仅使用系统夜间模式和系统前景色，不读取应用主题、宿主颜色或 Paint.color。</p><p>系统浅／深色 × 应用三种主题 × 两种宿主主题 × 三个图标：")
            .append(visible).append(" / 36 个正式图标可见；旧宿主着色对照中低对比度案例：").append(legacyFailure)
            .append("。字符串／Parcel 丢图片的案例：").append(transportWithoutImages).append("。</p>")
            .append("<p>左右击恢复第一版图形：原始鼠标外框、左右键填充、实心中轴线和横向分隔线，无独立滚轮及反色设计。继续跟随系统深浅模式。锚点保留选中 A 的 Abc，无 I 形光标。本机使用 AOSP API 34 原生图形绘制，不能代替 MagicOS 实机验收。</p><h2>图标放大预览</h2>");
        for(String mode:new String[]{"light","dark"})for(int action:new int[]{1,2,5})
            html.append("<img class=preview alt=\"").append(mode).append(" ").append(action).append("\" src=\"preview-").append(mode).append("-").append(action).append(".png\">");
        html.append("<h2>完整矩阵</h2><p>可见像素以 RGB 差值大于 32 计；零表示低对比度，不一定表示未绘制。原始指标见 results.json。</p><table><tr><th>系统／应用／宿主</th><th>动作</th><th>版本</th><th>可见像素</th><th>明暗差</th><th>PNG</th></tr>");
        for(int i=0;i<results.length();i++) {
            JSONObject row=results.getJSONObject(i);
            html.append("<tr><td>").append(row.getBoolean("systemLight")?"浅":"深").append(" / ").append(row.getString("appTheme"))
                .append(" / ").append(row.getBoolean("hostLight")?"浅":"深").append("</td><td>").append(row.getString("action"))
                .append("</td><td>").append(row.getString("variant")).append("</td><td>").append(row.getInt("visiblePixels"))
                .append("</td><td>").append(row.getInt("brightnessDelta")).append("</td><td><img src=\"").append(row.getString("png")).append("\"></td></tr>");
        }
        html.append("</table>");Files.write(new File(directory,"index.html").toPath(),html.toString().getBytes(StandardCharsets.UTF_8));
        assertTrue(String.join("; ",failures),failures.isEmpty());
    }

    @Test public void sameSpanRecolorsAfterSystemSwitchButIgnoresAppThemeAndPaint() {
        systemMode(true);
        Context owner=NativeMenuProbe.theme(RuntimeEnvironment.getApplication(),false,false);
        ImageSpan span=NativeMenuProbe.span(NativeMenuProbe.primary(NativeMenuProbe.createMenu(owner))[0].getTitle());
        WorkspaceSettingsStore settings=new WorkspaceSettingsStore(RuntimeEnvironment.getApplication());
        int[] light=null,dark=null;
        for(boolean systemLight:new boolean[]{true,false,true}) {
            systemMode(systemLight);
            int[] reference=null;
            for(String appTheme:new String[]{"light","dark","system"}) {
                settings.getPreferences().edit().putString("theme",appTheme).apply();
                Bitmap bitmap=raw(span,4,appTheme.equals("light")?Color.RED:Color.BLUE);
                int[] output=pixels(bitmap);bitmap.recycle();
                if(reference==null)reference=output;else assertArrayEquals("App/Paint changed system icon",reference,output);
            }
            if(systemLight) {
                if(light==null)light=reference;else assertArrayEquals("Returning to system light left stale tint",light,reference);
            } else dark=reference;
        }
        assertFalse("System switch must recolor the same span",java.util.Arrays.equals(light,dark));
    }

    @Test public void originalMouseShapesAndAnchorHasNoCaret() throws Exception {
        File directory=directory();
        for(boolean light:new boolean[]{true,false}) {
            systemMode(light);Context owner=NativeMenuProbe.theme(RuntimeEnvironment.getApplication(),!light,false);
            MenuItem[] items=NativeMenuProbe.primary(NativeMenuProbe.createMenu(owner));
            Bitmap left=raw(NativeMenuProbe.span(items[0].getTitle()),4,Color.MAGENTA);
            Bitmap right=raw(NativeMenuProbe.span(items[1].getTitle()),4,Color.MAGENTA);
            Bitmap anchor=raw(NativeMenuProbe.span(items[2].getTitle()),4,Color.MAGENTA);
            try {
                int alpha=Color.alpha(left.getPixel(24,60));assertTrue(alpha>150);
                assertTrue(Color.alpha(left.getPixel(34,32))>alpha*.8f);assertEquals(0,Color.alpha(right.getPixel(34,32)));
                assertTrue(Color.alpha(right.getPixel(62,32))>alpha*.8f);assertEquals(0,Color.alpha(left.getPixel(62,32)));
                int mirrorError=0,maxMirrorError=0;
                for(int y=0;y<96;y++)for(int x=0;x<96;x++) {
                    int a=Color.alpha(left.getPixel(x,y)),b=Color.alpha(right.getPixel(95-x,y));
                    int delta=Math.abs(a-b);mirrorError+=delta;maxMirrorError=Math.max(maxMirrorError,delta);
                }
                // Mirroring can change rasterized edge coverage quantization.
                // Permit two 1/16 coverage steps at edges, with less than 0.5/255 average error.
                assertTrue("Mirror edge error: "+maxMirrorError,maxMirrorError<=32);
                assertTrue("Mirror total error: "+mirrorError,mirrorError<96*96/2);
                for(Bitmap mouse:new Bitmap[]{left,right}) {
                    assertEquals("Lower body must remain empty",0,Color.alpha(mouse.getPixel(48,60)));
                    assertEquals("Original body interior",0,Color.alpha(mouse.getPixel(30,60)));
                    assertEquals("Outside the original 14dp mouse body",0,Color.alpha(mouse.getPixel(18,60)));
                    for(int y=16;y<40;y++)for(int x=44;x<52;x++)
                        assertTrue("Original 2dp centerline must stay solid",Color.alpha(mouse.getPixel(x,y))>alpha*.8f);
                    for(int y=40;y<44;y++)for(int x=28;x<68;x++)
                        assertTrue("Original horizontal divider at y=10..11",Color.alpha(mouse.getPixel(x,y))>alpha*.8f);
                    assertEquals("Below the original horizontal divider",0,Color.alpha(mouse.getPixel(32,46)));
                }
                for(int x=0;x<96;x++) {
                    assertEquals("Removed caret top",0,Color.alpha(anchor.getPixel(x,13)));
                    assertEquals("Removed caret bottom",0,Color.alpha(anchor.getPixel(x,81)));
                }
                assertEquals("A selection alpha must be applied once",Math.round(alpha*.24f),Color.alpha(anchor.getPixel(2,24)),1);
                for(int[] range:new int[][]{{4,36},{40,64},{68,92}}) {
                    int opaque=0;
                    for(int y=28;y<68;y++)for(int x=range[0];x<range[1];x++)if(Color.alpha(anchor.getPixel(x,y))>alpha*.8f)opaque++;
                    assertTrue("Abc letter missing",opaque>16);
                }
                Bitmap[] icons={left,right,anchor};
                for(int i=0;i<icons.length;i++) {
                    Bitmap preview=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888);
                    Canvas canvas=new Canvas(preview);canvas.drawColor(light?Color.WHITE:0xff191c1e);canvas.drawBitmap(icons[i],0,0,null);
                    save(preview,new File(directory,"preview-"+(light?"light":"dark")+"-"+items[i].getItemId()+".png"));preview.recycle();
                }
            } finally { left.recycle();right.recycle();anchor.recycle(); }
        }
    }
}
