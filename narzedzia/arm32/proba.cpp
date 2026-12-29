// Czy "OK Supla" dziala na 32-bitowym Androidzie: wczytuje model i nagranie tak jak aplikacja, bez Javy.
// JNIEnv jest udawane: obiekt to sciezka pola w ustawieniach, np. "cfg.modelConfig.transducer".
#include <dlfcn.h>
#include <jni.h>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>
typedef std::string S;
static S heard;
static std::vector<jfloat> wave;
static jobject obj(const S& s) { return (jobject) new S(s); }
static const S& str(const void* o) { return *(const S*) o; }
static S last(const S& p) { return p.substr(p.rfind('.') + 1); }
static S value(const S& p) {
  if (p[0] == '=') return p.substr(1);
  S n = last(p);
  if (p.find(".transducer.") != S::npos) return "haslo/" + n + ".onnx";
  if (n == "tokens") return "haslo/tokens.txt";
  if (n == "keywordsFile") return "haslo/hasla.txt";
  if (n == "provider") return "cpu";
  return "";
}
static void missing() { fprintf(stderr, "BRAK FUNKCJI JNI\n"); _Exit(3); }
static jclass getClass(JNIEnv*, jobject o) { return (jclass) o; }
static jclass findClass(JNIEnv*, const char* n) { return (jclass) obj(S("=") + n); }
static jfieldID fieldId(JNIEnv*, jclass, const char* n, const char*) { return (jfieldID) new S(n); }
static jmethodID methodId(JNIEnv*, jclass, const char* n, const char*) { return (jmethodID) new S(n); }
static jobject objectField(JNIEnv*, jobject o, jfieldID f) { return obj(str(o) + "." + str(f)); }
static jint intField(JNIEnv*, jobject, jfieldID f) {
  S n = str(f);
  return n == "sampleRate" ? 16000 : n == "featureDim" ? 80 : n == "numThreads" ? 1 : n == "maxActivePaths" ? 4 : n == "numTrailingBlanks" ? 2 : 0;
}
static jfloat floatField(JNIEnv*, jobject, jfieldID f) { S n = str(f); return n == "keywordsScore" ? 2.0f : n == "keywordsThreshold" ? 0.05f : 0.0f; }
static jboolean boolField(JNIEnv*, jobject, jfieldID) { return 0; }
static const char* chars(JNIEnv*, jstring s, jboolean*) { return strdup(value(str(s)).c_str()); }
static void freeChars(JNIEnv*, jstring, const char* c) { free((void*) c); }
static jstring newString(JNIEnv*, const char* c) { if (!strcmp(c, "OK_SUPLA")) heard = c; return (jstring) obj(S("=") + c); }
static jboolean check(JNIEnv*) { return 0; }
static jint throwNew(JNIEnv*, jclass, const char* m) { fprintf(stderr, "WYJATEK %s\n", m); _Exit(4); }
static void nothing(JNIEnv*) {}
static void drop(JNIEnv*, jobject) {}
static jsize length(JNIEnv*, jarray) { return wave.size(); }
static jfloat* floats(JNIEnv*, jfloatArray, jboolean*) { return wave.data(); }
static void freeFloats(JNIEnv*, jfloatArray, jfloat*, jint) {}
static jobjectArray newArray(JNIEnv*, jsize, jclass, jobject) { return (jobjectArray) obj("=tablica"); }
static void setItem(JNIEnv*, jobjectArray, jsize, jobject) {}
static jfloatArray newFloats(JNIEnv*, jsize) { return (jfloatArray) obj("=liczby"); }
static void setFloats(JNIEnv*, jfloatArray, jsize, jsize, const jfloat*) {}
static jobject newObject(JNIEnv*, jclass, jmethodID, va_list) { return obj("=wynik"); }

int main(int, char** a) {   // proba BIBLIOTEKA NAGRANIE.wav
  setvbuf(stdout, nullptr, _IONBF, 0);
  void* lib = dlopen(a[1], RTLD_NOW);
  if (!lib) { printf("dlopen: %s\n", dlerror()); return 2; }
  JNINativeInterface t;
  for (size_t i = 0; i < sizeof t / sizeof(void*); i++) ((void**) &t)[i] = (void*) missing;
  t.GetObjectClass = getClass; t.FindClass = findClass; t.GetFieldID = fieldId; t.GetMethodID = methodId; t.GetObjectField = objectField;
  t.GetIntField = intField; t.GetFloatField = floatField; t.GetBooleanField = boolField; t.GetStringUTFChars = chars; t.ReleaseStringUTFChars = freeChars;
  t.NewStringUTF = newString; t.ExceptionCheck = check; t.ExceptionClear = nothing; t.ExceptionDescribe = nothing; t.ThrowNew = throwNew; t.DeleteLocalRef = drop;
  t.GetArrayLength = length; t.GetFloatArrayElements = floats; t.ReleaseFloatArrayElements = freeFloats; t.NewObjectArray = newArray; t.SetObjectArrayElement = setItem;
  t.NewFloatArray = newFloats; t.SetFloatArrayRegion = setFloats; t.NewObjectV = newObject;
  JNIEnv env; env.functions = &t;
  S pre = "Java_com_k2fsa_sherpa_onnx_";
  auto f = [&](const char* n) { void* p = dlsym(lib, (pre + n).c_str()); if (!p) { printf("brak %s\n", n); _Exit(5); } return p; };
  FILE* w = fopen(a[2], "rb"); fseek(w, 44, SEEK_SET); short b[1600]; size_t n;
  std::vector<jfloat> all; while ((n = fread(b, 2, 1600, w)) > 0) for (size_t i = 0; i < n; i++) all.push_back(b[i] / 32768.0f);
  fclose(w);
  jobject self = obj("=ja");
  printf("ETAP wczytywanie modelu\n");
  jlong s = ((jlong (*)(JNIEnv*, jobject, jobject, jobject)) f("KeywordSpotter_newFromAsset"))(&env, self, self, obj("cfg"));
  printf("ETAP model wczytany\n");
  if (!s) return 6;
  jlong st = ((jlong (*)(JNIEnv*, jobject, jlong, jstring)) f("KeywordSpotter_createStream"))(&env, self, s, (jstring) obj("="));
  auto accept = (void (*)(JNIEnv*, jobject, jlong, jfloatArray, jint)) f("OnlineStream_acceptWaveform");
  auto ready = (jboolean (*)(JNIEnv*, jobject, jlong, jlong)) f("KeywordSpotter_isReady");
  auto decode = (void (*)(JNIEnv*, jobject, jlong, jlong)) f("KeywordSpotter_decode");
  auto result = (jobject (*)(JNIEnv*, jobject, jlong, jlong)) f("KeywordSpotter_getResult");
  for (size_t i = 0; i < all.size(); i += 1600) {
    wave.assign(all.begin() + i, all.begin() + (i + 1600 < all.size() ? i + 1600 : all.size()));
    accept(&env, self, st, (jfloatArray) self, 16000);
    while (ready(&env, self, s, st)) { decode(&env, self, s, st); result(&env, self, s, st); }
  }
  printf("ETAP koniec nagrania: %s\n", heard.empty() ? "cisza" : "HASLO");
  _Exit(0);
}
