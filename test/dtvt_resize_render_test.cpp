// Copyright (c) Shaobo Song
// Licensed under the MIT license.

#include "netxs/apps.hpp"
#include "vtm-common.hpp"

#include <cstdio>

using namespace netxs;

int main()
{
    // Exercise the real render handler with in-memory bitmaps. Never start IPC.
    auto view = ui::dtvt::ctor();
    view->errmsg = view->genmsg(ui::dtvt::msgs::no_signal);
    auto ok = true;
    auto check = [&](bool value, char const* name)
    {
        if (!value)
        {
            std::fprintf(stderr, "dtvt resize render: %s\n", name);
            ok = false;
        }
    };
    auto receive = [&](twod size, netxs::view glyph)
    {
        auto lock = view->stream.bitmap_dtvt.freeze();
        lock.thing.image.size(size);
        lock.thing.image.wipe(cell{}.txt(glyph).bgc(0xff123456).fgc(0xffabcdef));
    };
    auto render = [&](twod size)
    {
        view->base::extend({ {}, size });
        auto output = ui::face{};
        output.size(size);
        view->render(output);
        return output;
    };
    // Preserve the existing no-first-frame fallback path.
    auto startup = render({ 20, 6 });
    check(view->is_nodtvt() && view->splash.size() == startup.size(), "startup fallback");

    receive({ 4, 3 }, "A");
    auto enlarged = render({ 20, 6 });
    check(enlarged[{ 3, 2 }].txt() == "A", "enlarge preserves unscaled frame");
    check(enlarged[{ 4, 2 }].txt() != "A", "new columns are blank");
    check(enlarged[{ 0, 3 }].txt() != "A", "new rows are blank");
    // Repeated renders and changed incoming frames must not use a cached splash.
    receive({ 4, 3 }, "B");
    auto repeated = render({ 20, 6 });
    check(repeated[{ 0, 0 }].txt() == "B", "same-size repaint uses latest frame");
    receive({ 2, 1 }, "C");
    auto smaller_frame = render({ 20, 6 });
    check(smaller_frame[{ 0, 0 }].txt() == "C", "intermediate frame is visible");
    check(smaller_frame[{ 3, 2 }].txt() != "B", "old pixels are cleared");
    receive({ 4, 3 }, "D");
    auto cropped = render({ 2, 2 });
    check(cropped[{ 1, 1 }].txt() == "D", "shrink clips the frame");
    for (auto size : { twod{ 30, 8 }, twod{ 3, 2 }, twod{ 20, 6 } })
    {
        auto output = render(size);
        check(output[{ 0, 0 }].txt() == "D", "continuous resize retains frame");
        auto text = output.utf8();
        check(text.find("NO SIGNAL") == text.npos, "resize never shows no signal");
    }
    receive({ 20, 6 }, "E");
    auto matched = render({ 20, 6 });
    check(matched[{ 19, 5 }].txt() == "E", "matching frame replaces fallback");
    return ok ? 0 : 1;
}
