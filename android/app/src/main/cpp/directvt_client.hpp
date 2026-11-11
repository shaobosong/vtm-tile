// DirectVT client core. No process creation, terminal emulation or Android APIs.
#pragma once
#include "netxs/desktopio/input.hpp"
#include <optional>
#include <stdexcept>

namespace vtm_android {
using namespace netxs;
namespace wire = directvt::binary;
struct client {
    wire::bitmap_dtvt_t bitmap;
    input::key::kmap chords;
    text pending, outgoing;
    bool ready=false, closed=false;
    text clipboard;
    bool clipboard_changed=false,clipboard_requested=false;
    id_t clipboard_gear=1;
    int modifiers=0,mouse_buttons=0;
    std::optional<twod> mouse_position;
    ui32 mouse_sequence=0;
    ui64 tree_id=datetime::uniqueid(),focus_digest=0;
    static constexpr size_t limit=64*1024*1024;
    template<class T> void send(T& packet) { packet.sendfx([&](view data){outgoing.append(data);}); }
    void start(int columns,int rows) {
        wire::marker marker{0,{columns,rows}};
        outgoing.append(marker.data(),marker.size());
        focus(true);
    }
    static void require(bool value) {if(!value)throw std::runtime_error("Invalid DirectVT frame");}
    template<class T> static T take(view& data) {
        require(data.size()>=sizeof(T));auto [value]=wire::stream::take<T>(data);return value;
    }
    static void validate_bitmap(view data) {
        take<id_t>(data);auto area=take<rect>(data);
        require(area.size.x>0 && area.size.y>0 && area.size.x<=4096 && area.size.y<=4096);
        auto cells=si64(area.size.x)*area.size.y;require(cells<=1048576);
        si64 offset=0;
        while(!data.empty()) {
            auto op=take<byte>(data);
            if(op==wire::bitmap_dtvt_t::subtype::mov) {offset=take<sz_t>(data);require(offset<cells);}
            else if(op==wire::bitmap_dtvt_t::subtype::rep) {offset+=take<sz_t>(data);require(offset<=cells);}
            else {
                require(op<wire::bitmap_dtvt_t::subtype::dif && offset++<cells);
                auto skip=[&](size_t n){require(data.size()>=n);data.remove_prefix(n);};
                if(op & wire::bitmap_dtvt_t::bgclr)skip(sizeof(argb));
                if(op & wire::bitmap_dtvt_t::fgclr)skip(sizeof(argb));
                if(op & wire::bitmap_dtvt_t::style)skip(sizeof(cell{}.stl()));
                if(op & wire::bitmap_dtvt_t::rastr)skip(sizeof(cell{}.img()));
                if(op & wire::bitmap_dtvt_t::glyph) {auto n=take<byte>(data);require(n<=sizeof(cell{}.egc()));skip(n);}
            }
        }
    }
    bool feed(view data) {
        require(pending.size()+data.size()<=limit);pending.append(data);bool changed=false;
        while(pending.size()>=5) {
            auto bytes=view{pending};auto size=take<sz_t>(bytes);auto kind=take<wire::type>(bytes);
            require(size>=5 && size<=limit);if(pending.size()<size)break;
            auto payload=bytes.substr(0,size-5);
            if(kind==wire::bitmap_dtvt_t::kind) {
                validate_bitmap(payload);bitmap.get(payload);ready=true;changed=true;
                auto jumbos=cell::glyf::jumbos();
                wire::request_gc_t request;
                for(auto token:jumbos.unk)request.push(token);
                if(jumbos.unk.size()){send(request);jumbos.unk.clear();}
            }
            else if(kind==wire::jgc_list_t::kind) {
                while(!payload.empty()) {
                    auto n=take<sz_t>(payload);auto type=take<wire::type>(payload);
                    require(n>=17 && n<=payload.size()+5 && type==wire::jgc_element_t::kind);
                    auto item=payload.substr(0,n-5);payload.remove_prefix(n-5);
                    auto token=take<ui64>(item);auto length=take<sz_t>(item);require(length==item.size());
                    auto jumbos=cell::glyf::jumbos();jumbos.set(token,item);changed=true;
                }
            }
            else if(kind==wire::sysclose_t::kind)throw std::runtime_error("Remote DirectVT session closed");
            else if(kind==wire::clipdata_t::kind) {
                take<id_t>(payload);take<netxs::time>(payload);take<twod>(payload);
                auto n=take<sz_t>(payload);require(n<=1048576 && n<=payload.size());
                clipboard=payload.substr(0,n);clipboard_changed=true;
            }
            else if(kind==wire::clipdata_request_t::kind) {clipboard_gear=take<id_t>(payload);clipboard_requested=true;}
            pending.erase(0,size);
        }
        require(outgoing.size()<=limit);return changed;
    }
    void key(int vk,view text,int mods,int state,int payload=0) {
        for(auto [bit,code] : {std::pair{1,input::key::LeftCtrl},std::pair{4,input::key::LeftAlt},std::pair{16,input::key::LeftShift}}) {
            if((modifiers & bit)!=(mods & bit)) {
                wire::syskeybd_t modifier;auto& rec=input::key::map::data(code);
                modifiers=(modifiers & ~bit)|(mods & bit);modifier.gear_id=1;modifier.keycode=code;modifier.virtcod=rec.vkey;modifier.scancod=rec.scan;
                modifier.timecod=datetime::now();modifier.ctlstat=modifiers;modifier.keystat=(mods & bit)?1:0;chords.build(modifier);modifier.set();send(modifier);
            }
        }
        if(vk==16 || vk==17 || vk==18 || (!vk && text.empty()))return;
        wire::syskeybd_t key;
        key.timecod=datetime::now();key.gear_id=1;key.virtcod=vk;key.cluster=text;key.ctlstat=mods;
        key.keystat=state;key.payload=payload;
        for(int id=0;id<256;++id)if(input::key::map::data(id).vkey==vk && vk){key.keycode=id;key.scancod=input::key::map::data(id).scan;break;}
        if(payload==0)chords.build(key);key.set();send(key);
    }
    void resize(int columns,int rows) {
        require(columns>0 && rows>0 && columns<=4096 && rows<=4096);
        wire::syswinsz_t size;size.set(id_t{1},twod{columns,rows});send(size);
    }
    void send_mouse(twod position, int mods, int buttons, bool moving,
                    int wheel = 0, bool horizontal = false, int status = input::mouse::stat::ok) {
        wire::sysmouse_t packet;
        packet.gear_id = 1;
        packet.ctlstat = mods;
        packet.timecod = datetime::now();
        packet.enabled = status;
        packet.buttons = buttons;
        packet.dragged = moving && buttons != 0;
        packet.hzwheel = horizontal;
        packet.wheelsi = wheel;
        packet.wheelfp = static_cast<float>(wheel);
        packet.coordxy = position;
        packet.changed = ++mouse_sequence;
        packet.set();
        send(packet);
    }
    void mouse(int button, twod position, bool pressed, int mods) {
        if (button >= 64 && button <= 67) {
            if (pressed) {
                send_mouse(position, mods, mouse_buttons, false, button % 2 ? -1 : 1, button >= 66);
                mouse_position = position;
            }
            return;
        }
        auto next_buttons = mouse_buttons;
        switch (button) {
            case 0: netxs::set_bit<input::mouse::buttons::left>(next_buttons, pressed); break;
            case 1: netxs::set_bit<input::mouse::buttons::middle>(next_buttons, pressed); break;
            case 2: netxs::set_bit<input::mouse::buttons::right>(next_buttons, pressed); break;
            case 32: break; // Motion; preserve the current buttons.
            default: return;
        }
        auto moved = mouse_position != position;
        if (moved && next_buttons != mouse_buttons) {
            // VTM dispatches button edges before updating the pointer for that packet.
            send_mouse(position, mods, mouse_buttons, true);
        }
        if (button != 32 || moved) {
            send_mouse(position, mods, next_buttons, button == 32);
        }
        mouse_buttons = next_buttons;
        mouse_position = position;
    }
    void cancel_mouse(int mods) {
        if (mouse_buttons && mouse_position) {
            send_mouse(*mouse_position, mods, 0, false, 0, false, input::mouse::stat::halt);
        }
        mouse_buttons = 0;
        mouse_position.reset();
    }
    void focus(bool active) {
        if (!active) cancel_mouse(modifiers);
        wire::sysfocus_t packet;packet.set(id_t{1},active,0,si64(tree_id),++focus_digest);send(packet);
        if(!active){wire::syskeybd_t reset;chords.reset(reset);modifiers=0;}
    }
    void clipboard_reply(view value) {
        require(value.size()<=1048576);wire::clipdata_t reply;
        reply.set(clipboard_gear,datetime::now(),dot_00,text{value},mime::textonly,text{});send(reply);
    }
};
}
