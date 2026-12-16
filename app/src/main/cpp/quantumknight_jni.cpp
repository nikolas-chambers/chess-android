// JNI shim over the QuantumKnight engine (git submodule at ../../../quantum-knight).
//
// The engine source is used exactly as-is: chess.cpp is compiled with
// -Dmain=qk_engine_unused_main so its UCI main() never links a second entry
// point, and this file only *declares* the engine's existing global functions
// (identical signatures/layouts) and forwards to them.
//
// Engine state is global and not thread-safe, so every entry point is
// serialized on one mutex, and init (piece values + Zobrist) happens once.

#include <jni.h>
#include <mutex>
#include <string>
#include <vector>

// --- declarations mirroring chess.cpp (same layout/signatures) ---
struct Move { int from, to, promo, flag; };
struct Undo { int captured, castling, epSquare, kingW, kingB; int capSq; };

extern int sideToMove;

void initVal();
void initZobrist();
void setFen(const std::string &fen);
void legalMoves(std::vector<Move> &out);
std::string moveStr(const Move &m);
Move searchBest(int maxDepth);
Move searchTimed(long long budgetMs);
int evaluate();
bool inCheck(int us);
void setPersonality(const std::string &n);
unsigned long long perft(int depth);

namespace {

std::mutex gMutex;
std::once_flag gInitFlag;

void ensureInit() {
    std::call_once(gInitFlag, [] {
        initVal();
        initZobrist();
    });
}

std::string toStd(JNIEnv *env, jstring s) {
    if (s == nullptr) return {};
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_nikc_chess_QuantumKnightEngine_nativeBestMove(
        JNIEnv *env, jclass, jstring fen, jint movetimeMs, jint depth, jstring personality) {
    std::lock_guard<std::mutex> lock(gMutex);
    ensureInit();
    std::string pers = toStd(env, personality);
    if (!pers.empty()) setPersonality(pers);
    setFen(toStd(env, fen));
    Move b = (depth > 0) ? searchBest(depth)
                         : searchTimed(movetimeMs > 0 ? movetimeMs : 1000);
    std::string out = moveStr(b);
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jobjectArray JNICALL
Java_com_nikc_chess_QuantumKnightEngine_nativeLegalMoves(
        JNIEnv *env, jclass, jstring fen) {
    std::lock_guard<std::mutex> lock(gMutex);
    ensureInit();
    setFen(toStd(env, fen));
    std::vector<Move> moves;
    legalMoves(moves);
    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(
            static_cast<jsize>(moves.size()), stringClass, nullptr);
    for (std::size_t i = 0; i < moves.size(); ++i) {
        std::string uci = moveStr(moves[i]);
        jstring js = env->NewStringUTF(uci.c_str());
        env->SetObjectArrayElement(result, static_cast<jsize>(i), js);
        env->DeleteLocalRef(js);
    }
    return result;
}

JNIEXPORT jint JNICALL
Java_com_nikc_chess_QuantumKnightEngine_nativeEvaluate(
        JNIEnv *env, jclass, jstring fen) {
    std::lock_guard<std::mutex> lock(gMutex);
    ensureInit();
    setFen(toStd(env, fen));
    return static_cast<jint>(evaluate()); // centipawns, White-perspective
}

JNIEXPORT jboolean JNICALL
Java_com_nikc_chess_QuantumKnightEngine_nativeInCheck(
        JNIEnv *env, jclass, jstring fen) {
    std::lock_guard<std::mutex> lock(gMutex);
    ensureInit();
    setFen(toStd(env, fen));
    return inCheck(sideToMove) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_nikc_chess_QuantumKnightEngine_nativePerft(
        JNIEnv *env, jclass, jstring fen, jint depth) {
    std::lock_guard<std::mutex> lock(gMutex);
    ensureInit();
    setFen(toStd(env, fen));
    return static_cast<jlong>(perft(depth));
}

} // extern "C"
