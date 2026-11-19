// In-memory protocol replay only. Never creates a VTM session or process.
#include "../android/app/src/main/cpp/directvt_client.hpp"
#include "../android/app/src/main/cpp/directvt_snapshot.hpp"
#include "netxs/desktopio/console.hpp"
#include "netxs/desktopio/system.hpp"
#include <iostream>
using namespace vtm_android;

void replay_committed_text() {
    client sender;
    for (auto [vk, value] : { std::pair{74, view{"j"}}, {75, "k"}, {81, "q"}, {191, "?"},
                              {0, "中"}, {0, "\xCC\x81"}, {0, "\xF0\x9F\x98\x80"} }) {
        sender.key(vk, value, 0, 1);
        sender.key(vk, value, 0, 0);
    }
    events::auth indexer;
    input::hids gear{indexer};
    os::vt::vtty terminal;
    // Only collect bytes in memory. No create(), console, writer thread or child process.
    terminal.attached = true;
    auto bytes = view{sender.outgoing};
    int count = 0;
    while (!bytes.empty()) {
        auto length = client::take<sz_t>(bytes);
        auto kind = client::take<wire::type>(bytes);
        client::require(kind == wire::syskeybd_t::kind && length >= 5 && length - 5 <= bytes.size());
        auto body = bytes.substr(0, length - 5);
        bytes.remove_prefix(length - 5);
        wire::syskeybd_t packet;
        packet.get(body);
        client::require(packet.payload == input::keybd::type::keypress);
        client::require(packet.keystat == (count++ % 2 == 0 ? 1 : 0));
        gear.cluster = packet.cluster;
        gear.keycode = packet.keycode;
        gear.ctlstat = packet.ctlstat;
        gear.keystat = packet.keystat;
        terminal.keybd(gear, false, input::keybd::prot::vt);
    }
    client::require(count == 14 && terminal.writebuf == "jkq?中\xCC\x81\xF0\x9F\x98\x80");
    terminal.writebuf.clear();
    sender.outgoing.clear();
    sender.key(0, "pasted", 0, 1, input::keybd::type::keypaste);
    auto paste = view{sender.outgoing};
    client::take<sz_t>(paste);client::take<wire::type>(paste);
    wire::syskeybd_t packet;packet.get(paste);
    client::require(packet.payload == input::keybd::type::keypaste);
    terminal.paste(packet.cluster, true, input::keybd::prot::vt);
    client::require(terminal.writebuf == "\x1b[200~pasted\x1b[201~");
    terminal.attached = false;
}

struct mouse_replay : input::mouse {
    core targets;
    std::vector<fp2d> clicks;
    int doubles = 0;
    int multiples = 0;
    std::vector<fp2d> drag_origins;
    int drag_starts = 0;
    int drag_stops = 0;
    int wheels = 0;
    int halts = 0;
    ui32 sequence = 0;

    mouse_replay() {
        targets.crop({ 12, 8 });
        prime = dot_mx;
        delay = std::chrono::seconds(1);
    }
    void fire(hint event) override {
        // hids::fire resolves the target at the previous system pointer position.
        coord = prime;
        if (event == (input::key::MouseClick | 1)) clicks.push_back(coord);
        if (event == (input::key::MouseDoubleClick | 1)) ++doubles;
        if (event == (input::key::MouseMultiClick | 1)) ++multiples;
        if (event == (input::key::MouseDragStart | 1)) { ++drag_starts;drag_origins.push_back(pressxy); }
        if (event == (input::key::MouseDragStop | 1)) ++drag_stops;
        if (event == input::key::MouseWheel) wheels += whlsi;
    }
    bool fire_fast() override { return false; }
    void feed(client& sender) {
        auto bytes = view{ sender.outgoing };
        while (!bytes.empty()) {
            auto length = client::take<sz_t>(bytes);
            auto kind = client::take<wire::type>(bytes);
            client::require(kind == wire::sysmouse_t::kind && length >= 5 && length - 5 <= bytes.size());
            auto body = bytes.substr(0, length - 5);
            bytes.remove_prefix(length - 5);
            wire::sysmouse_t packet;
            packet.get(body);
            client::require(packet.changed == ++sequence);
            if (packet.enabled == input::mouse::stat::halt) {
                client::require(packet.buttons == 0);
                ++halts;
                // The console dispatches halt to hids::deactivate.
                pressed = bttn_id = m_sys.buttons = 0;
                dragged = false;
            } else {
                update(packet, targets);
            }
        }
        sender.outgoing.clear();
    }
};

bool replay_mouse_events() {
    client sender;
    mouse_replay receiver;
    auto tap = [&](twod position) {
        sender.mouse(0, position, true, 0);
        sender.mouse(0, position, false, 0);
        receiver.feed(sender);
    };
    tap({ 1, 1 });
    tap({ 8, 5 });
    tap({ 8, 5 });
    if (receiver.clicks != std::vector<fp2d>{ { 1, 1 }, { 8, 5 }, { 8, 5 } }
        || receiver.doubles != 1 || receiver.drag_starts != 0 || receiver.sequence != 8) return false;

    sender.mouse(0, { 2, 2 }, true, 0);
    sender.mouse(32, { 6, 4 }, true, 0);
    sender.mouse(0, { 6, 4 }, false, 0);
    sender.mouse(65, { 1, 2 }, true, 0);
    receiver.feed(sender);
    if (receiver.drag_starts != 1 || receiver.drag_stops != 1 || receiver.wheels != -1) return false;

    sender.mouse(0, { 7, 7 }, true, 0);
    sender.cancel_mouse(0);
    receiver.feed(sender);
    if (receiver.halts != 1 || receiver.clicks.size() != 3 || receiver.pressed != 0) return false;
    tap({ 3, 2 });
    if (receiver.clicks.size() != 4 || receiver.clicks.back() != fp2d{ 3, 2 }) return false;

    sender.mouse(0, { 3, 2 }, true, 0);
    sender.mouse(2, { 3, 2 }, true, 0);
    sender.mouse(0, { 3, 2 }, false, 0);
    receiver.feed(sender);
    return receiver.pressed == 1 << input::mouse::buttons::right;
}

void replay_aligned_clicks() {
    client sender;
    mouse_replay receiver;
    const twod anchor{ 3, 2 };
    // The Android gesture replay asserts these same effective cells for three
    // physical presses at A, A+(1,1), A+(-1,-1), with sub-threshold jitter.
    for (int count = 0; count < 3; ++count) {
        sender.mouse(0, anchor, true, 0);
        sender.mouse(32, anchor, true, 0); // Same-cell motion cannot introduce a drag.
        sender.mouse(0, anchor, false, 0);
        receiver.feed(sender);
    }
    client::require(receiver.clicks == std::vector<fp2d>{ anchor, anchor, anchor }
        && receiver.doubles == 1 && receiver.multiples == 1 && receiver.drag_starts == 0);

    sender.mouse(0, anchor, true, 0);
    sender.mouse(32, anchor + twod{ 2, 1 }, true, 0);
    sender.mouse(0, anchor + twod{ 2, 1 }, false, 0);
    receiver.feed(sender);
    client::require(receiver.drag_origins == std::vector<fp2d>{ anchor }
        && receiver.drag_stops == 1 && receiver.clicks.size() == 3 && receiver.pressed == 0);

    client raw_sender;
    mouse_replay raw_receiver;
    for (twod position : { anchor, anchor + twod{ 1, 0 } }) {
        raw_sender.mouse(0, position, true, 0);
        raw_sender.mouse(0, position, false, 0);
        raw_receiver.feed(raw_sender);
    }
    client::require(raw_receiver.doubles == 0 && raw_receiver.clicks.size() == 2);
}

struct snapshot_cell {
    ui32 foreground, background, effects;
    si32 width, height, x, y;
    text glyph;
};

void replay_display_frames() {
    constexpr int columns = 6;
    constexpr int rows = 3;
    constexpr auto background = 0xff112233u;
    constexpr auto faint = 1u << 8;
    constexpr auto underline = 1u << 2;
    auto require = [](bool condition, const char* message) {
        if (!condition) throw std::runtime_error(message);
    };
    client receiver;
    wire::bitmap_dtvt_t encoder;
    flag abort = false;
    sz_t delta = 0;
    auto frame = [&](core image) {
        encoder.set(0, {}, image, abort, delta);
        encoder.sendfx([&](view packet) { receiver.feed(packet); });
        require(receiver.bitmap.image == encoder.image, "Decoded grid differs from encoded frame");
        auto snapshot = make_screen_snapshot(receiver.bitmap.image);
        require(receiver.bitmap.image == encoder.image, "Snapshot modified the delta baseline");
        auto data = view{ snapshot };
        auto width = client::take<si32>(data);
        auto height = client::take<si32>(data);
        require(width == columns && height == rows, "Unexpected snapshot dimensions");
        std::vector<snapshot_cell> cells;
        for (int index = 0; index < width * height; ++index) {
            snapshot_cell item{
                client::take<ui32>(data), client::take<ui32>(data), client::take<ui32>(data),
                client::take<si32>(data), client::take<si32>(data),
                client::take<si32>(data), client::take<si32>(data), {},
            };
            auto length = client::take<sz_t>(data);
            require(length <= data.size(), "Truncated snapshot glyph");
            item.glyph = data.substr(0, length);
            data.remove_prefix(length);
            cells.push_back(std::move(item));
        }
        require(data.empty(), "Extra snapshot bytes");
        return cells;
    };
    auto base = cell{}.fgc(argb{ 0xfff0f0f0u }).bgc(argb{ background });
    auto wide = [&](int offset, view glyph = "中") {
        return cell{ base }.txt(glyph, 2, 1, offset, 1);
    };
    auto cursor = cell{}.bgc(argb{ 0xff0066ffu }).fgc(argb{ 0xffffffffu });
    core initial;
    initial.crop({ columns, rows }, base);
    initial[{ 0, 0 }] = wide(1);
    initial[{ 1, 0 }] = wide(2);
    initial[{ 0, 0 }].set_cursor(text_cursor::block, cursor);
    initial[{ 5, 0 }] = wide(1);
    initial[{ 0, 1 }] = wide(2);
    initial[{ 1, 1 }] = wide(2);
    initial[{ 3, 1 }] = wide(1);
    initial[{ 4, 1 }] = wide(2, "文");
    initial[{ 0, 2 }] = cell{ base }.txt('a').fnt(true);
    initial[{ 1, 2 }] = cell{ base }.txt('b').fnt(true).bld(true);
    initial[{ 2, 2 }] = cell{ base }.txt('c').fnt(true).inv(true);
    auto snapshot = frame(initial);
    require(snapshot[0].glyph == "中" && snapshot[1].glyph == "中", "Complete wide glyph was lost");
    require(snapshot[0].background == snapshot[1].background && snapshot[1].background != background,
            "Block cursor failed to cover the paired cell");
    require(snapshot[5].glyph == "中" && snapshot[6].glyph == "中"
            && snapshot[5].background == background && snapshot[6].background == background,
            "Edge fragments must remain visible without pairing across rows");
    for (auto index : { 7, 9, 10 }) {
        require(snapshot[index].glyph.empty() && snapshot[index].background == background,
                "Interior unmatched fragment must keep its background without glyph ink");
    }
    require(snapshot[12].effects == faint && snapshot[13].effects == (faint | 1u)
            && snapshot[14].effects == (faint | 16u), "Snapshot lost faint or its combined styles");

    auto edge_cursor = initial;
    edge_cursor[{ 5, 0 }].set_cursor(text_cursor::I_bar, cursor);
    edge_cursor[{ 0, 2 }].set_cursor(text_cursor::I_bar, cursor);
    snapshot = frame(edge_cursor);
    require(snapshot[5].glyph == "中" && snapshot[5].background != background
            && snapshot[6].glyph == "中" && snapshot[6].background == background,
            "I-bar on a clipped glyph changed the next row");
    require(snapshot[12].background != background && snapshot[13].background == background,
            "I-bar on a single-width glyph changed its neighbor");

    auto scrolled = initial;
    std::copy(initial.begin() + columns, initial.end(), scrolled.begin());
    std::fill(scrolled.begin() + 2 * columns, scrolled.end(), base);
    scrolled[{ 2, 2 }] = wide(1);
    scrolled[{ 3, 2 }] = wide(2);
    scrolled[{ 3, 2 }].set_cursor(text_cursor::underline, cursor);
    snapshot = frame(scrolled);
    require(snapshot[1].glyph.empty() && snapshot[1].background == background,
            "Scroll delta retained a wide-glyph remnant or its cursor");
    require(snapshot[14].effects == underline && snapshot[15].effects == underline,
            "Underline cursor failed to cover both cells");

    // A server-provided cursor on the other half takes precedence over expansion.
    scrolled[{ 2, 2 }].set_cursor(text_cursor::block, cursor);
    snapshot = frame(scrolled);
    require(snapshot[14].background != background && snapshot[14].effects == 0
            && snapshot[15].background == background && snapshot[15].effects == underline,
            "Cursor expansion overrode an explicit server style");

    for (auto column : { 2, 3 }) {
        scrolled[{ 2, 2 }].set_cursor(text_cursor::none);
        scrolled[{ 3, 2 }].set_cursor(text_cursor::none);
        scrolled[{ column, 2 }].set_cursor(text_cursor::I_bar, cursor);
        snapshot = frame(scrolled);
        require(snapshot[14].background == snapshot[15].background && snapshot[14].background != background
                && snapshot[14].foreground == snapshot[15].foreground,
                "I-bar failed to highlight both halves of a wide glyph");
    }

    scrolled[{ 3, 2 }].set_cursor(text_cursor::none);
    snapshot = frame(scrolled);
    require(snapshot[14].background == background && snapshot[15].background == background
            && snapshot[14].effects == 0 && snapshot[15].effects == 0,
            "Hidden or moved cursor left a style behind");

    scrolled[{ 2, 2 }] = base;
    snapshot = frame(scrolled);
    require(snapshot[15].glyph.empty() && snapshot[15].background == background,
            "Clearing one half left its old partner visible");
}

int main(){
 try {
  client receiver;receiver.start(80,24);receiver.outgoing.clear();
  core image;image.crop({3,2});image.wipe(cell{}.txt("a").fgc(argb{0xff12abcd}));
  wire::bitmap_dtvt_t encoder;flag abort=false;sz_t delta=0;
  auto packet=[&]{encoder.set(0,{},image,abort,delta);text bytes;encoder.sendfx([&](view data){bytes=data;});return bytes;};
  auto data=packet();
  for(size_t i=0;i<data.size();++i)receiver.feed(view{data}.substr(i,1));
  if(!receiver.ready || receiver.bitmap.image.size()!=twod{3,2} || receiver.bitmap.image.begin()->txt()!="a")return 1;
  image=encoder.image;image.begin()->txt("中");data=packet();receiver.feed(data);
  if(receiver.bitmap.image.begin()->txt()!="中")return 2;
  image=encoder.image;
  *image.begin({ 0, 0 }) = cell{}.txt("中", 2, 1, 1, 1);
  *image.begin({ 1, 0 }) = cell{}.txt("中", 2, 1, 2, 1);
  *image.begin({ 1, 1 }) = cell{}.txt("中", 2, 1, 0, 1);
  *image.begin({ 2, 1 }) = cell{}.txt("中", 2, 1, 2, 0);
  receiver.feed(packet());
  if (receiver.bitmap.image.begin({ 1, 0 })->whxy() != std::tuple{ 2, 1, 2, 1 }
      || receiver.bitmap.image.begin({ 1, 1 })->whxy() != std::tuple{ 2, 1, 0, 1 }
      || receiver.bitmap.image.begin({ 2, 1 })->whxy() != std::tuple{ 2, 1, 2, 0 }) return 9;
  image=encoder.image;
  *image.begin({ 1, 0 }) = cell{}.txt(' ');
  image.crop({ 4, 3 });
  receiver.feed(packet());
  if (receiver.bitmap.image.size() != twod{ 4, 3 }
      || receiver.bitmap.image.begin({ 1, 0 })->txt() != " "
      || receiver.bitmap.image.begin({ 3, 2 })->txt() != image.mark().txt()) return 10;
  receiver.key('J',"\n",1,1);receiver.key('J',"\n",1,0);receiver.key(0,"",0,0);
  if(receiver.outgoing.empty())return 3;
  bool ctrlJ=false;
  auto keys=view{receiver.outgoing};
  while(!keys.empty()){
      auto length=client::take<sz_t>(keys);auto kind=client::take<wire::type>(keys);
      if(length<5 || length-5>keys.size())return 6;
      auto body=keys.substr(0,length-5);keys.remove_prefix(length-5);
      if(kind==wire::syskeybd_t::kind){wire::syskeybd_t event;event.get(body);
          if(event.virtcod=='J' && event.keystat==1)ctrlJ=event.keycode==input::key::KeyJ && event.cluster=="\n" && event.ctlstat==1;
      }
  }
  if(!ctrlJ)return 7;
  receiver.outgoing.clear();receiver.key(0,"中文",0,1,2);
  auto ime=view{receiver.outgoing};client::take<sz_t>(ime);client::take<wire::type>(ime);
  wire::syskeybd_t textEvent;textEvent.get(ime);
  if(textEvent.payload!=2 || textEvent.virtcod!=0 || textEvent.cluster!="中文")return 8;

  bool rejected=false;try{receiver.feed(view{"\0\0\0\0x",5});}catch(const std::exception&){rejected=true;}
  if(!rejected)return 4;
  replay_committed_text();
  if (!replay_mouse_events()) return 11;
  replay_aligned_clicks();
  replay_display_frames();
  std::cout<<"DirectVT frame, snapshot, and input replays passed\n";
 }catch(const std::exception& e){std::cerr<<e.what();return 5;}
}
