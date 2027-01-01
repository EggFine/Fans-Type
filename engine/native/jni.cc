#include <jni.h>

#include <exception>
#include <string>
#include <vector>

#include "session.h"

// Text crosses as UTF-8 bytes: JNI's own strings cannot hold emoji and rare characters as librime writes them.

namespace {
Session* From(jlong handle) { return reinterpret_cast<Session*>(handle); }

jbyteArray Bytes(JNIEnv* env, const std::string& text) {
  jbyteArray array = env->NewByteArray(static_cast<jsize>(text.size()));
  if (array) {
    env->SetByteArrayRegion(array, 0, static_cast<jsize>(text.size()), reinterpret_cast<const jbyte*>(text.data()));
  }
  return array;
}

jlong Open(JNIEnv* env, jclass, jstring shared_dir, jstring user_dir, jstring schema_id, jint fuzzy, jstring scheme) {
  const char* shared = env->GetStringUTFChars(shared_dir, nullptr);
  const char* user = env->GetStringUTFChars(user_dir, nullptr);
  const char* schema = env->GetStringUTFChars(schema_id, nullptr);
  const char* own = env->GetStringUTFChars(scheme, nullptr);
  Session* session = nullptr;
  try {
    session = Session::Open(shared, user, schema, static_cast<unsigned>(fuzzy), own);
  } catch (...) {
    // Nothing may be thrown into Java. A damaged dictionary counts as one that cannot be loaded, and is copied again
  }
  env->ReleaseStringUTFChars(shared_dir, shared);
  env->ReleaseStringUTFChars(user_dir, user);
  env->ReleaseStringUTFChars(schema_id, schema);
  env->ReleaseStringUTFChars(scheme, own);
  return reinterpret_cast<jlong>(session);
}
jboolean Process(JNIEnv*, jclass, jlong handle, jint key) { return From(handle)->Process(key); }
jboolean Ends(JNIEnv*, jclass, jlong handle, jint key) { return From(handle)->Ends(key); }
void Select(JNIEnv*, jclass, jlong handle, jint index) { From(handle)->Select(index); }
jboolean IsLearned(JNIEnv*, jclass, jlong handle, jint index) { return From(handle)->IsLearned(index); }
void Forget(JNIEnv*, jclass, jlong handle, jint index) { From(handle)->Forget(index); }
jbyteArray PinAt(JNIEnv* env, jclass, jlong handle, jint index) { return Bytes(env, From(handle)->PinAt(index)); }
void SetPins(JNIEnv* env, jclass, jlong handle, jbyteArray bytes) {
  std::string text(env->GetArrayLength(bytes), '\0');
  env->GetByteArrayRegion(bytes, 0, static_cast<jsize>(text.size()), reinterpret_cast<jbyte*>(text.data()));
  std::vector<std::string> pins;
  for (size_t start = 0, end; (end = text.find('\0', start)) != std::string::npos; start = end + 1)
    pins.push_back(text.substr(start, end - start));
  From(handle)->SetPins(pins);
}
void PickReading(JNIEnv*, jclass, jlong handle, jint index) { From(handle)->PickReading(index); }
void Commit(JNIEnv*, jclass, jlong handle) { From(handle)->Commit(); }
void Clear(JNIEnv*, jclass, jlong handle) { From(handle)->Clear(); }
void Close(JNIEnv*, jclass, jlong handle) { delete From(handle); }
void SetPrivate(JNIEnv*, jclass, jlong handle, jboolean on) { From(handle)->SetPrivate(on); }
void SetTraditional(JNIEnv*, jclass, jlong handle, jboolean on) { From(handle)->SetTraditional(on); }
void Flush(JNIEnv*, jclass, jlong handle) { From(handle)->Flush(); }
jbyteArray Words(JNIEnv* env, jclass, jlong handle) {
  try {
    return Bytes(env, From(handle)->Words());
  } catch (const std::exception&) {  // no memory for so many words
    return Bytes(env, "");
  }
}
jbyteArray Output(JNIEnv* env, jclass, jlong handle, jint count) { return Bytes(env, From(handle)->Output(count)); }
jbyteArray Candidates(JNIEnv* env, jclass, jlong handle, jint from, jint count) {
  return Bytes(env, From(handle)->Candidates(from, count));
}

jbyteArray Readings(JNIEnv* env, jclass, jlong handle) { return Bytes(env, From(handle)->ReadingList()); }

const JNINativeMethod kMethods[] = {
    {"open", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;ILjava/lang/String;)J", reinterpret_cast<void*>(Open)},
    {"close", "(J)V", reinterpret_cast<void*>(Close)},
    {"process", "(JI)Z", reinterpret_cast<void*>(Process)},
    {"ends", "(JI)Z", reinterpret_cast<void*>(Ends)},
    {"select", "(JI)V", reinterpret_cast<void*>(Select)},
    {"isLearned", "(JI)Z", reinterpret_cast<void*>(IsLearned)},
    {"forget", "(JI)V", reinterpret_cast<void*>(Forget)},
    {"pinAt", "(JI)[B", reinterpret_cast<void*>(PinAt)},
    {"setPins", "(J[B)V", reinterpret_cast<void*>(SetPins)},
    {"readings", "(J)[B", reinterpret_cast<void*>(Readings)},
    {"pickReading", "(JI)V", reinterpret_cast<void*>(PickReading)},
    {"commit", "(J)V", reinterpret_cast<void*>(Commit)},
    {"clear", "(J)V", reinterpret_cast<void*>(Clear)},
    {"setPrivate", "(JZ)V", reinterpret_cast<void*>(SetPrivate)},
    {"setTraditional", "(JZ)V", reinterpret_cast<void*>(SetTraditional)},
    {"flush", "(J)V", reinterpret_cast<void*>(Flush)},
    {"words", "(J)[B", reinterpret_cast<void*>(Words)},
    {"output", "(JI)[B", reinterpret_cast<void*>(Output)},
    {"candidates", "(JII)[B", reinterpret_cast<void*>(Candidates)},
};
}  // namespace

extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void*) {
  JNIEnv* env;
  if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
  jclass bridge = env->FindClass("com/eggfine/fanstype/engine/RimeNative");
  if (!bridge || env->RegisterNatives(bridge, kMethods, std::size(kMethods)) != JNI_OK) return JNI_ERR;
  return JNI_VERSION_1_6;
}
