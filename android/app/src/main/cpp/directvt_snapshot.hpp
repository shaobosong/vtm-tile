// Render the Android snapshot without altering the DirectVT delta baseline.
#pragma once

#include "netxs/desktopio/directvt.hpp"

namespace vtm_android {
    inline netxs::text make_screen_snapshot(const netxs::core& image) {
        using namespace netxs;
        text result;
        auto add = [&](si32 value) { directvt::binary::fuse_ext(result, value); };
        auto color = [](const argb& value) {
            return si32(ui32(value.chan.a) << 24 | ui32(value.chan.r) << 16
                      | ui32(value.chan.g) << 8 | value.chan.b);
        };
        auto [columns, rows] = image.size();
        add(columns);
        add(rows);
        auto source = image.begin();
        for (int row = 0; row < rows; ++row) {
            for (int column = 0; column < columns; ++column, ++source) {
                auto display = *source;
                auto [width, height, x, y] = source->whxy();
                if (width == 2 && height == 1 && y == 1 && (x == 1 || x == 2)) {
                    auto step = x == 1 ? 1 : -1;
                    auto partner_column = column + step;
                    if (partner_column >= 0 && partner_column < columns) {
                        auto& partner = *(source + step);
                        if (partner.whxy() != std::tuple{ 2, 1, x + step, 1 } || !source->same_txt(partner)) {
                            display.set_gc();
                        } else if (source->cur() == text_cursor::none && partner.cur() != text_cursor::none) {
                            // draw_cursor renders I-bar as a block in the Android snapshot.
                            // Preserve the remote palette indices, including the default color sentinel.
                            constexpr auto cursor_mask = cell::body::cursor_mask
                                                       | cell::body::curbgc_mask | cell::body::curfgc_mask;
                            display.stl() = (display.stl() & ~cursor_mask) | (partner.stl() & cursor_mask);
                        }
                    }
                }
                display.draw_cursor();
                auto glyph = display.txt();
                auto [display_width, display_height, offset_x, offset_y] = display.whxy();
                add(color(display.fgc()));
                add(color(display.bgc()));
                // Android's local snapshot uses com.termux.terminal.TextStyle effect bits.
                add((display.bld() ? 1 : 0) | (display.itc() ? 2 : 0)
                  | (display.und() ? 4 : 0) | (display.blk() ? 8 : 0)
                  | (display.inv() ? 16 : 0) | (display.hid() ? 32 : 0)
                  | (display.stk() ? 64 : 0) | (display.fnt() ? 1 << 8 : 0));
                add(display_width);
                add(display_height);
                add(offset_x);
                add(offset_y);
                add(si32(glyph.size()));
                result.append(glyph);
            }
        }
        return result;
    }
}
