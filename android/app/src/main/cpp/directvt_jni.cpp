#include <jni.h>
#include <mutex>
#include <map>
#include <memory>
#include "directvt_client.hpp"
#include "directvt_snapshot.hpp"
using namespace vtm_android;
namespace {
std::mutex guard;
std::map<jlong,std::unique_ptr<client>> clients;
jlong next_id=1;
client& get(jlong id){auto i=clients.find(id);if(i==clients.end())throw std::runtime_error("Closed DirectVT connection");return *i->second;}
text bytes(JNIEnv* e,jbyteArray value){text result(e->GetArrayLength(value),'\0');e->GetByteArrayRegion(value,0,result.size(),reinterpret_cast<jbyte*>(result.data()));return result;}
jbyteArray array(JNIEnv* e,view value){auto result=e->NewByteArray(value.size());if(result)e->SetByteArrayRegion(result,0,value.size(),reinterpret_cast<const jbyte*>(value.data()));return result;}
void error(JNIEnv* e,const std::exception& ex){e->ThrowNew(e->FindClass("java/lang/IllegalStateException"),ex.what());}
}
extern "C" JNIEXPORT jlong JNICALL Java_io_vtm_tile_DirectVtNative_create(JNIEnv* e,jobject,jint x,jint y){
 std::lock_guard lock(guard);try{auto c=std::make_unique<client>();c->start(x,y);auto id=next_id++;clients.emplace(id,std::move(c));return id;}catch(const std::exception& ex){error(e,ex);return 0;}}
extern "C" JNIEXPORT void JNICALL Java_io_vtm_tile_DirectVtNative_close(JNIEnv*,jobject,jlong id){std::lock_guard lock(guard);clients.erase(id);}
extern "C" JNIEXPORT jboolean JNICALL Java_io_vtm_tile_DirectVtNative_feed(JNIEnv* e,jobject,jlong id,jbyteArray data){std::lock_guard lock(guard);try{return get(id).feed(bytes(e,data));}catch(const std::exception& ex){error(e,ex);return false;}}
extern "C" JNIEXPORT jbyteArray JNICALL Java_io_vtm_tile_DirectVtNative_drain(JNIEnv* e,jobject,jlong id){std::lock_guard lock(guard);try{auto data=std::exchange(get(id).outgoing,{});return array(e,data);}catch(const std::exception& ex){error(e,ex);return nullptr;}}
extern "C" JNIEXPORT void JNICALL Java_io_vtm_tile_DirectVtNative_key(JNIEnv* e,jobject,jlong id,jint vk,jbyteArray data,jint mods,jint state,jint payload){std::lock_guard lock(guard);try{get(id).key(vk,bytes(e,data),mods,state,payload);}catch(const std::exception& ex){error(e,ex);}}
extern "C" JNIEXPORT void JNICALL Java_io_vtm_tile_DirectVtNative_resize(JNIEnv* e,jobject,jlong id,jint x,jint y){std::lock_guard lock(guard);try{get(id).resize(x,y);}catch(const std::exception& ex){error(e,ex);}}
extern "C" JNIEXPORT void JNICALL Java_io_vtm_tile_DirectVtNative_focus(JNIEnv* e,jobject,jlong id,jboolean active){std::lock_guard lock(guard);try{get(id).focus(active);}catch(const std::exception& ex){error(e,ex);}}
extern "C" JNIEXPORT void JNICALL Java_io_vtm_tile_DirectVtNative_mouse(JNIEnv* e,jobject,jlong id,jint button,jint x,jint y,jboolean pressed,jint mods){std::lock_guard lock(guard);try{
 get(id).mouse(button,{x,y},pressed,mods);
}catch(const std::exception& ex){error(e,ex);}}
extern "C" JNIEXPORT void JNICALL Java_io_vtm_tile_DirectVtNative_cancelMouse(JNIEnv* e,jobject,jlong id,jint mods){std::lock_guard lock(guard);try{
 get(id).cancel_mouse(mods);
}catch(const std::exception& ex){error(e,ex);}}
extern "C" JNIEXPORT jbyteArray JNICALL Java_io_vtm_tile_DirectVtNative_snapshot(JNIEnv* e, jobject, jlong id) {
    std::lock_guard lock(guard);
    try {
        return array(e, make_screen_snapshot(get(id).bitmap.image));
    } catch (const std::exception& ex) {
        error(e, ex);
        return nullptr;
    }
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_io_vtm_tile_DirectVtNative_clipboard(JNIEnv* e,jobject,jlong id){std::lock_guard lock(guard);try{
 auto& c=get(id);text result;
 if(c.clipboard_changed){result=char(1)+c.clipboard;c.clipboard_changed=false;}
 else if(c.clipboard_requested){result=char(2);c.clipboard_requested=false;}
 return array(e,result);
}catch(const std::exception& ex){error(e,ex);return nullptr;}}
extern "C" JNIEXPORT void JNICALL Java_io_vtm_tile_DirectVtNative_clipboardReply(JNIEnv* e,jobject,jlong id,jbyteArray text){std::lock_guard lock(guard);try{get(id).clipboard_reply(bytes(e,text));}catch(const std::exception& ex){error(e,ex);}}
