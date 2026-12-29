// Zamiast libandroid.so i liblog.so z Androida: pliki aplikacji z biezacego folderu i dziennik na ekran.
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
typedef struct { void* data; long size; } AAsset;
void* AAssetManager_fromJava(void* e, void* o) { return o; }
AAsset* AAssetManager_open(void* m, const char* name, int mode) {
  FILE* f = fopen(name, "rb"); if (!f) { printf("nie ma pliku %s\n", name); return 0; }
  AAsset* a = malloc(sizeof *a); fseek(f, 0, SEEK_END); a->size = ftell(f); rewind(f); a->data = malloc(a->size); fread(a->data, 1, a->size, f); fclose(f); return a;
}
long AAsset_getLength(AAsset* a) { return a->size; }
const void* AAsset_getBuffer(AAsset* a) { return a->data; }
void AAsset_close(AAsset* a) { free(a->data); free(a); }
int __android_log_vprint(int p, const char* t, const char* f, va_list l) { return p < 5 ? 0 : (vfprintf(stderr, f, l), fputc('\n', stderr), 0); }
int __android_log_print(int p, const char* t, const char* f, ...) { va_list l; va_start(l, f); __android_log_vprint(p, t, f, l); va_end(l); return 0; }
int __android_log_write(int p, const char* t, const char* m) { return p < 5 ? 0 : fprintf(stderr, "%s\n", m); }
