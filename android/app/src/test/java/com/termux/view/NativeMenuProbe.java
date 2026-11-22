package com.termux.view;

import android.content.Context;
import android.os.Parcel;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ImageSpan;
import android.view.ContextThemeWrapper;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.PopupMenu;

/** Shared diagnostics use the real production menu factory, never a session or remote process. */
final class NativeMenuProbe {
    static Context theme(Context base,boolean light,boolean menu) {
        int theme=menu?(light?android.R.style.Theme_DeviceDefault_Light:android.R.style.Theme_DeviceDefault)
            :(light?android.R.style.Theme_Material_Light_NoActionBar:android.R.style.Theme_Material_NoActionBar);
        return new ContextThemeWrapper(base,theme);
    }

    static Menu createMenu(Context context) {
        TerminalView owner=new TerminalView(context,null);
        Menu menu=new PopupMenu(context,new View(context)).getMenu();
        new LongPressActionMenu(owner,true,0,0).onCreateActionMode(null,menu);
        return menu;
    }

    static MenuItem[] primary(Menu menu) {
        return new MenuItem[]{menu.findItem(LongPressActionMenu.LEFT),menu.findItem(LongPressActionMenu.RIGHT),
            menu.findItem(LongPressActionMenu.ANCHOR)};
    }

    static int spanCount(CharSequence title) {
        return title instanceof Spanned?((Spanned)title).getSpans(0,title.length(),ImageSpan.class).length:0;
    }

    static ImageSpan span(CharSequence title) {
        return ((Spanned)title).getSpans(0,title.length(),ImageSpan.class)[0];
    }

    static CharSequence parcel(CharSequence title) {
        Parcel parcel=Parcel.obtain();
        try {
            TextUtils.writeToParcel(title,parcel,0);
            parcel.setDataPosition(0);
            return TextUtils.CHAR_SEQUENCE_CREATOR.createFromParcel(parcel);
        } finally { parcel.recycle(); }
    }
}
