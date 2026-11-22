package com.termux.view;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,34,35},application=Application.class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
public class NativeMenuTransportTest {
    @Test public void textViewPreservesProductionSpansButStringAndParcelDiscardTheImages() {
        Context context=NativeMenuProbe.theme(RuntimeEnvironment.getApplication(),false,false);
        Menu menu=NativeMenuProbe.createMenu(context);
        assertEquals(7,menu.size());
        for(MenuItem item:NativeMenuProbe.primary(menu)) {
            CharSequence title=item.getTitle();
            assertEquals("\uFFFC",title.toString());
            assertEquals(1,NativeMenuProbe.spanCount(title));
            TextView view=new TextView(context);view.setText(title);
            assertEquals(1,NativeMenuProbe.spanCount(view.getText()));
            CharSequence transported=NativeMenuProbe.parcel(title);
            assertEquals(title.toString(),transported.toString());
            assertEquals(0,NativeMenuProbe.spanCount(transported));
            assertEquals(0,NativeMenuProbe.spanCount(title.toString()));
            assertFalse(item.getContentDescription().toString().isEmpty());
            assertEquals(item.getContentDescription(),item.getTitleCondensed());
            assertEquals(item.getContentDescription().toString(),NativeMenuProbe.parcel(item.getContentDescription()).toString());
            System.out.println("API "+Build.VERSION.SDK_INT+" "+item.getContentDescription()
                +": TextView=1 image span, String=0, Parcel=0; title remains U+FFFC; accessible label survives.");
        }
    }
}
