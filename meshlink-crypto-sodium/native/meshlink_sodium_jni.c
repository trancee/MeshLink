/*
 * JNI bridge from the Sodium*Jni objects (androidMain) to libsodium (ADR 0004 "Binding"). It calls only sodium_init,
 * crypto_generichash_blake2b, crypto_hash_sha256, crypto_kdf_hkdf_sha256_extract and _expand,
 * crypto_sign_ed25519_seed_keypair, _detached and _verify_detached, crypto_scalarmult_curve25519 and
 * _base, crypto_aead_chacha20poly1305_ietf_encrypt and _decrypt, crypto_kem_mlkem768_seed_keypair,
 * _enc_deterministic and _dec, crypto_kem_xwing_seed_keypair, _enc_deterministic and _dec,
 * randombytes_buf and sodium_memzero. JNI_OnLoad registers the natives, so it is the only exported
 * symbol. The Kotlin side validates every length, and the bridge checks them again before libsodium
 * reads memory: a wrong length or count throws IllegalArgumentException. A libsodium error on
 * caller-controlled input is a bug and throws IllegalStateException; a refusal of peer-controlled
 * bytes returns NULL with no exception pending. Fixed-size secrets are copied into stack buffers, and
 * any copy the VM makes of an array's elements is zeroed, before return (ADR 0023).
 */
#include <jni.h>
#include <stdint.h>
#include <sodium.h>

#define SODIUM_PACKAGE "ch/trancee/meshlink/crypto/sodium/"
#define COUNT(array) ((jint) (sizeof array / sizeof array[0]))

static void throw_state(JNIEnv *env, const char *message) {
    jclass type = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (type != NULL) {
        (*env)->ThrowNew(env, type, message);
    }
}

static void throw_argument(JNIEnv *env, const char *message) {
    jclass type = (*env)->FindClass(env, "java/lang/IllegalArgumentException");
    if (type != NULL) {
        (*env)->ThrowNew(env, type, message);
    }
}

/*
 * A Java array's elements, borrowed: give_back releases them without copying back, and
 * give_back_result copies them back first. Either zeroes a copy the VM made.
 */
typedef struct {
    jbyteArray array;
    jbyte *bytes;
    jsize length;
    jboolean copy;
} borrowed;

static int borrow(JNIEnv *env, jbyteArray array, borrowed *out) {
    if (array == NULL) { throw_argument(env, "null array"); return 0; }
    out->array = array;
    out->copy = JNI_FALSE;
    out->length = (*env)->GetArrayLength(env, array);
    out->bytes = (*env)->GetByteArrayElements(env, array, &out->copy);
    return out->bytes != NULL;
}

static void give_back(JNIEnv *env, borrowed *b) {
    if (b->copy) {
        sodium_memzero(b->bytes, (size_t) b->length);
    }
    (*env)->ReleaseByteArrayElements(env, b->array, b->bytes, JNI_ABORT);
}

static void give_back_result(JNIEnv *env, borrowed *b) {
    if (b->copy) {
        (*env)->ReleaseByteArrayElements(env, b->array, b->bytes, JNI_COMMIT);
    }
    give_back(env, b);
}

/* A new array of length elements, borrowed for writing; NULL with an exception pending if that fails. */
static int borrow_new(JNIEnv *env, jsize length, borrowed *out) {
    jbyteArray array = (*env)->NewByteArray(env, length);
    return array != NULL && borrow(env, array, out);
}

#define BYTES(b) ((const unsigned char *) (b).bytes)

/* Copies exactly length bytes of array into out; throws IllegalArgumentException for any other length. */
static int copy_in(JNIEnv *env, jbyteArray array, unsigned char *out, jsize length) {
    if (array == NULL || (*env)->GetArrayLength(env, array) != length) {
        throw_argument(env, "wrong input length");
        return 0;
    }
    (*env)->GetByteArrayRegion(env, array, 0, length, (jbyte *) out);
    return 1;
}

static jbyteArray new_array(JNIEnv *env, const unsigned char *bytes, jsize length) {
    jbyteArray result = (*env)->NewByteArray(env, length);
    if (result != NULL) {
        (*env)->SetByteArrayRegion(env, result, 0, length, (const jbyte *) bytes);
    }
    return result;
}

static jbyteArray blake2b(JNIEnv *env, jobject self, jint out_length, jbyteArray input, jbyteArray key) {
    (void) self;
    unsigned char out[crypto_generichash_blake2b_BYTES_MAX];
    unsigned char key_bytes[crypto_generichash_blake2b_KEYBYTES_MAX];
    jsize key_length = key == NULL ? 0 : (*env)->GetArrayLength(env, key);
    if (out_length < 1 || out_length > crypto_generichash_blake2b_BYTES_MAX ||
        key_length > crypto_generichash_blake2b_KEYBYTES_MAX) {
        throw_argument(env, "wrong BLAKE2b key or output length");
        return NULL;
    }
    if (key_length > 0) {
        (*env)->GetByteArrayRegion(env, key, 0, key_length, (jbyte *) key_bytes);
    }
    borrowed in;
    if (!borrow(env, input, &in)) {
        sodium_memzero(key_bytes, sizeof key_bytes);
        return NULL;
    }
    int status = crypto_generichash_blake2b(out, (size_t) out_length, BYTES(in), (unsigned long long) in.length,
                                            key_length == 0 ? NULL : key_bytes, (size_t) key_length);
    give_back(env, &in);
    sodium_memzero(key_bytes, sizeof key_bytes);
    jbyteArray result = NULL;
    if (status != 0) {
        throw_state(env, "crypto_generichash_blake2b failed");
    } else {
        result = new_array(env, out, out_length);
    }
    sodium_memzero(out, sizeof out);
    return result;
}

static jbyteArray sha256(JNIEnv *env, jobject self, jbyteArray input) {
    (void) self;
    unsigned char out[crypto_hash_sha256_BYTES];
    borrowed in;
    if (!borrow(env, input, &in)) return NULL;
    int status = crypto_hash_sha256(out, BYTES(in), (unsigned long long) in.length);
    give_back(env, &in);
    jbyteArray result = status == 0 ? new_array(env, out, crypto_hash_sha256_BYTES) : NULL;
    if (status != 0) throw_state(env, "crypto_hash_sha256 failed");
    sodium_memzero(out, sizeof out);
    return result;
}

static jbyteArray hkdf_sha256_extract(JNIEnv *env, jobject self, jbyteArray salt, jbyteArray ikm) {
    (void) self;
    unsigned char prk[crypto_kdf_hkdf_sha256_KEYBYTES];
    borrowed salt_in;
    borrowed ikm_in;
    if (!borrow(env, salt, &salt_in)) {
        return NULL;
    }
    if (!borrow(env, ikm, &ikm_in)) {
        give_back(env, &salt_in);
        return NULL;
    }
    int status = crypto_kdf_hkdf_sha256_extract(prk, BYTES(salt_in), (size_t) salt_in.length, BYTES(ikm_in),
                                                (size_t) ikm_in.length);
    give_back(env, &ikm_in);
    give_back(env, &salt_in);
    jbyteArray result = NULL;
    if (status != 0) {
        throw_state(env, "crypto_kdf_hkdf_sha256_extract failed");
    } else {
        result = new_array(env, prk, crypto_kdf_hkdf_sha256_KEYBYTES);
    }
    sodium_memzero(prk, sizeof prk);
    return result;
}

static jbyteArray hkdf_sha256_expand(JNIEnv *env, jobject self, jbyteArray prk, jbyteArray info, jint length) {
    (void) self;
    unsigned char prk_bytes[crypto_kdf_hkdf_sha256_KEYBYTES];
    if (length < 0) {
        throw_argument(env, "negative HKDF output length");
        return NULL;
    }
    if (!copy_in(env, prk, prk_bytes, crypto_kdf_hkdf_sha256_KEYBYTES)) {
        return NULL;
    }
    borrowed out = {0};
    borrowed info_in;
    int has_out = borrow_new(env, length, &out);
    if (!has_out || !borrow(env, info, &info_in)) {
        if (has_out) {
            give_back(env, &out);
        }
        sodium_memzero(prk_bytes, sizeof prk_bytes);
        return NULL;
    }
    int status = crypto_kdf_hkdf_sha256_expand((unsigned char *) out.bytes, (size_t) length,
                                               (const char *) info_in.bytes, (size_t) info_in.length, prk_bytes);
    give_back(env, &info_in);
    sodium_memzero(prk_bytes, sizeof prk_bytes);
    if (status != 0) {
        give_back(env, &out);
        throw_state(env, "crypto_kdf_hkdf_sha256_expand failed");
        return NULL;
    }
    give_back_result(env, &out);
    return out.array;
}

static jbyteArray ed25519_public_key(JNIEnv *env, jobject self, jbyteArray seed) {
    (void) self;
    unsigned char seed_bytes[crypto_sign_ed25519_SEEDBYTES];
    unsigned char public_key[crypto_sign_ed25519_PUBLICKEYBYTES];
    unsigned char secret_key[crypto_sign_ed25519_SECRETKEYBYTES];
    if (!copy_in(env, seed, seed_bytes, crypto_sign_ed25519_SEEDBYTES)) {
        return NULL;
    }
    int status = crypto_sign_ed25519_seed_keypair(public_key, secret_key, seed_bytes);
    sodium_memzero(seed_bytes, sizeof seed_bytes);
    sodium_memzero(secret_key, sizeof secret_key);
    if (status != 0) {
        throw_state(env, "crypto_sign_ed25519_seed_keypair failed");
        return NULL;
    }
    return new_array(env, public_key, crypto_sign_ed25519_PUBLICKEYBYTES);
}

static jbyteArray ed25519_sign(JNIEnv *env, jobject self, jbyteArray seed, jbyteArray message) {
    (void) self;
    unsigned char seed_bytes[crypto_sign_ed25519_SEEDBYTES];
    unsigned char public_key[crypto_sign_ed25519_PUBLICKEYBYTES];
    unsigned char secret_key[crypto_sign_ed25519_SECRETKEYBYTES];
    unsigned char signature[crypto_sign_ed25519_BYTES];
    if (!copy_in(env, seed, seed_bytes, crypto_sign_ed25519_SEEDBYTES)) {
        return NULL;
    }
    borrowed message_in;
    if (!borrow(env, message, &message_in)) {
        sodium_memzero(seed_bytes, sizeof seed_bytes);
        return NULL;
    }
    int status = crypto_sign_ed25519_seed_keypair(public_key, secret_key, seed_bytes);
    if (status == 0) {
        status = crypto_sign_ed25519_detached(signature, NULL, BYTES(message_in), (unsigned long long) message_in.length,
                                              secret_key);
    }
    give_back(env, &message_in);
    sodium_memzero(seed_bytes, sizeof seed_bytes);
    sodium_memzero(secret_key, sizeof secret_key);
    if (status != 0) {
        throw_state(env, "crypto_sign_ed25519_detached failed");
        return NULL;
    }
    return new_array(env, signature, crypto_sign_ed25519_BYTES);
}

static jboolean ed25519_verify(JNIEnv *env, jobject self, jbyteArray public_key, jbyteArray message,
                               jbyteArray signature) {
    (void) self;
    unsigned char public_key_bytes[crypto_sign_ed25519_PUBLICKEYBYTES];
    unsigned char signature_bytes[crypto_sign_ed25519_BYTES];
    if (!copy_in(env, public_key, public_key_bytes, crypto_sign_ed25519_PUBLICKEYBYTES) ||
        !copy_in(env, signature, signature_bytes, crypto_sign_ed25519_BYTES)) {
        return JNI_FALSE;
    }
    borrowed message_in;
    if (!borrow(env, message, &message_in)) {
        return JNI_FALSE;
    }
    int status = crypto_sign_ed25519_verify_detached(signature_bytes, BYTES(message_in),
                                                     (unsigned long long) message_in.length, public_key_bytes);
    give_back(env, &message_in);
    return status == 0 ? JNI_TRUE : JNI_FALSE;
}

static jbyteArray x25519_public_key(JNIEnv *env, jobject self, jbyteArray secret_key) {
    (void) self;
    unsigned char secret_key_bytes[crypto_scalarmult_curve25519_SCALARBYTES];
    unsigned char public_key[crypto_scalarmult_curve25519_BYTES];
    if (!copy_in(env, secret_key, secret_key_bytes, crypto_scalarmult_curve25519_SCALARBYTES)) {
        return NULL;
    }
    int status = crypto_scalarmult_curve25519_base(public_key, secret_key_bytes);
    sodium_memzero(secret_key_bytes, sizeof secret_key_bytes);
    if (status != 0) {
        throw_state(env, "crypto_scalarmult_curve25519_base failed");
        return NULL;
    }
    return new_array(env, public_key, crypto_scalarmult_curve25519_BYTES);
}

static jbyteArray x25519(JNIEnv *env, jobject self, jbyteArray secret_key, jbyteArray public_key) {
    (void) self;
    unsigned char secret_key_bytes[crypto_scalarmult_curve25519_SCALARBYTES];
    unsigned char public_key_bytes[crypto_scalarmult_curve25519_BYTES];
    unsigned char shared[crypto_scalarmult_curve25519_BYTES];
    if (!copy_in(env, public_key, public_key_bytes, crypto_scalarmult_curve25519_BYTES) ||
        !copy_in(env, secret_key, secret_key_bytes, crypto_scalarmult_curve25519_SCALARBYTES)) {
        return NULL;
    }
    int status = crypto_scalarmult_curve25519(shared, secret_key_bytes, public_key_bytes);
    sodium_memzero(secret_key_bytes, sizeof secret_key_bytes);
    jbyteArray result = status == 0 ? new_array(env, shared, crypto_scalarmult_curve25519_BYTES) : NULL;
    sodium_memzero(shared, sizeof shared);
    return result;
}

static jbyteArray chacha20poly1305_seal(JNIEnv *env, jobject self, jbyteArray key, jbyteArray nonce,
                                        jbyteArray plaintext, jbyteArray associated_data) {
    (void) self;
    unsigned char key_bytes[crypto_aead_chacha20poly1305_ietf_KEYBYTES];
    unsigned char nonce_bytes[crypto_aead_chacha20poly1305_ietf_NPUBBYTES];
    if (plaintext == NULL ||
        (*env)->GetArrayLength(env, plaintext) > INT32_MAX - crypto_aead_chacha20poly1305_ietf_ABYTES) {
        throw_argument(env, "plaintext too long");
        return NULL;
    }
    if (!copy_in(env, nonce, nonce_bytes, crypto_aead_chacha20poly1305_ietf_NPUBBYTES) ||
        !copy_in(env, key, key_bytes, crypto_aead_chacha20poly1305_ietf_KEYBYTES)) {
        return NULL;
    }
    borrowed message;
    borrowed ad;
    borrowed out = {0};
    int status = -1;
    if (borrow(env, plaintext, &message)) {
        if (borrow(env, associated_data, &ad)) {
            if (borrow_new(env, message.length + crypto_aead_chacha20poly1305_ietf_ABYTES, &out)) {
                status = crypto_aead_chacha20poly1305_ietf_encrypt((unsigned char *) out.bytes, NULL, BYTES(message),
                                                                   (unsigned long long) message.length, BYTES(ad),
                                                                   (unsigned long long) ad.length, NULL, nonce_bytes,
                                                                   key_bytes);
                if (status == 0) {
                    give_back_result(env, &out);
                } else {
                    give_back(env, &out);
                    throw_state(env, "crypto_aead_chacha20poly1305_ietf_encrypt failed");
                }
            }
            give_back(env, &ad);
        }
        give_back(env, &message);
    }
    sodium_memzero(key_bytes, sizeof key_bytes);
    return status == 0 ? out.array : NULL;
}

static jbyteArray chacha20poly1305_open(JNIEnv *env, jobject self, jbyteArray key, jbyteArray nonce,
                                        jbyteArray ciphertext, jbyteArray associated_data) {
    (void) self;
    unsigned char key_bytes[crypto_aead_chacha20poly1305_ietf_KEYBYTES];
    unsigned char nonce_bytes[crypto_aead_chacha20poly1305_ietf_NPUBBYTES];
    if (ciphertext == NULL || (*env)->GetArrayLength(env, ciphertext) < crypto_aead_chacha20poly1305_ietf_ABYTES) {
        throw_argument(env, "ciphertext shorter than its tag");
        return NULL;
    }
    if (!copy_in(env, nonce, nonce_bytes, crypto_aead_chacha20poly1305_ietf_NPUBBYTES) ||
        !copy_in(env, key, key_bytes, crypto_aead_chacha20poly1305_ietf_KEYBYTES)) {
        return NULL;
    }
    borrowed sealed;
    borrowed ad;
    borrowed out = {0};
    int status = -1;
    if (borrow(env, ciphertext, &sealed)) {
        if (borrow(env, associated_data, &ad)) {
            if (borrow_new(env, sealed.length - crypto_aead_chacha20poly1305_ietf_ABYTES, &out)) {
                status = crypto_aead_chacha20poly1305_ietf_decrypt((unsigned char *) out.bytes, NULL, NULL,
                                                                   BYTES(sealed), (unsigned long long) sealed.length,
                                                                   BYTES(ad), (unsigned long long) ad.length,
                                                                   nonce_bytes, key_bytes);
                if (status == 0) {
                    give_back_result(env, &out);
                } else {
                    give_back(env, &out);
                }
            }
            give_back(env, &ad);
        }
        give_back(env, &sealed);
    }
    sodium_memzero(key_bytes, sizeof key_bytes);
    return status == 0 ? out.array : NULL;
}

static jbyteArray mlkem768_keypair(JNIEnv *env, jobject self, jbyteArray seed) {
    (void) self;
    unsigned char seed_bytes[crypto_kem_mlkem768_SEEDBYTES];
    unsigned char keys[crypto_kem_mlkem768_PUBLICKEYBYTES + crypto_kem_mlkem768_SECRETKEYBYTES];
    if (!copy_in(env, seed, seed_bytes, crypto_kem_mlkem768_SEEDBYTES)) {
        return NULL;
    }
    int status = crypto_kem_mlkem768_seed_keypair(keys, keys + crypto_kem_mlkem768_PUBLICKEYBYTES, seed_bytes);
    sodium_memzero(seed_bytes, sizeof seed_bytes);
    jbyteArray result = NULL;
    if (status != 0) {
        throw_state(env, "crypto_kem_mlkem768_seed_keypair failed");
    } else {
        result = new_array(env, keys, (jsize) sizeof keys);
    }
    sodium_memzero(keys, sizeof keys);
    return result;
}

static jbyteArray mlkem768_encapsulate(JNIEnv *env, jobject self, jbyteArray public_key, jbyteArray seed) {
    (void) self;
    unsigned char public_key_bytes[crypto_kem_mlkem768_PUBLICKEYBYTES];
    unsigned char seed_bytes[32];
    unsigned char out[crypto_kem_mlkem768_CIPHERTEXTBYTES + crypto_kem_mlkem768_SHAREDSECRETBYTES];
    if (!copy_in(env, public_key, public_key_bytes, crypto_kem_mlkem768_PUBLICKEYBYTES) ||
        !copy_in(env, seed, seed_bytes, (jsize) sizeof seed_bytes)) {
        return NULL;
    }
    int status = crypto_kem_mlkem768_enc_deterministic(out, out + crypto_kem_mlkem768_CIPHERTEXTBYTES,
                                                       public_key_bytes, seed_bytes);
    sodium_memzero(seed_bytes, sizeof seed_bytes);
    jbyteArray result = status == 0 ? new_array(env, out, (jsize) sizeof out) : NULL;
    sodium_memzero(out, sizeof out);
    return result;
}

static jbyteArray mlkem768_decapsulate(JNIEnv *env, jobject self, jbyteArray secret_key, jbyteArray ciphertext) {
    (void) self;
    unsigned char secret_key_bytes[crypto_kem_mlkem768_SECRETKEYBYTES];
    unsigned char ciphertext_bytes[crypto_kem_mlkem768_CIPHERTEXTBYTES];
    unsigned char shared[crypto_kem_mlkem768_SHAREDSECRETBYTES];
    if (!copy_in(env, ciphertext, ciphertext_bytes, crypto_kem_mlkem768_CIPHERTEXTBYTES) ||
        !copy_in(env, secret_key, secret_key_bytes, crypto_kem_mlkem768_SECRETKEYBYTES)) {
        return NULL;
    }
    int status = crypto_kem_mlkem768_dec(shared, ciphertext_bytes, secret_key_bytes);
    sodium_memzero(secret_key_bytes, sizeof secret_key_bytes);
    jbyteArray result = NULL;
    if (status != 0) {
        throw_state(env, "crypto_kem_mlkem768_dec failed");
    } else {
        result = new_array(env, shared, crypto_kem_mlkem768_SHAREDSECRETBYTES);
    }
    sodium_memzero(shared, sizeof shared);
    return result;
}

static jbyteArray xwing_public_key(JNIEnv *env, jobject self, jbyteArray seed) {
    (void) self;
    unsigned char seed_bytes[crypto_kem_xwing_SEEDBYTES];
    unsigned char public_key[crypto_kem_xwing_PUBLICKEYBYTES];
    unsigned char secret_key[crypto_kem_xwing_SECRETKEYBYTES];
    if (!copy_in(env, seed, seed_bytes, crypto_kem_xwing_SEEDBYTES)) {
        return NULL;
    }
    int status = crypto_kem_xwing_seed_keypair(public_key, secret_key, seed_bytes);
    sodium_memzero(seed_bytes, sizeof seed_bytes);
    sodium_memzero(secret_key, sizeof secret_key);
    if (status != 0) {
        throw_state(env, "crypto_kem_xwing_seed_keypair failed");
        return NULL;
    }
    return new_array(env, public_key, crypto_kem_xwing_PUBLICKEYBYTES);
}

static jbyteArray xwing_encapsulate(JNIEnv *env, jobject self, jbyteArray public_key, jbyteArray seed) {
    (void) self;
    unsigned char public_key_bytes[crypto_kem_xwing_PUBLICKEYBYTES];
    unsigned char seed_bytes[64];
    unsigned char out[crypto_kem_xwing_CIPHERTEXTBYTES + crypto_kem_xwing_SHAREDSECRETBYTES];
    if (!copy_in(env, public_key, public_key_bytes, crypto_kem_xwing_PUBLICKEYBYTES) ||
        !copy_in(env, seed, seed_bytes, (jsize) sizeof seed_bytes)) {
        return NULL;
    }
    int status = crypto_kem_xwing_enc_deterministic(out, out + crypto_kem_xwing_CIPHERTEXTBYTES, public_key_bytes,
                                                    seed_bytes);
    sodium_memzero(seed_bytes, sizeof seed_bytes);
    jbyteArray result = status == 0 ? new_array(env, out, (jsize) sizeof out) : NULL;
    sodium_memzero(out, sizeof out);
    return result;
}

static jbyteArray xwing_decapsulate(JNIEnv *env, jobject self, jbyteArray secret_key, jbyteArray ciphertext) {
    (void) self;
    unsigned char secret_key_bytes[crypto_kem_xwing_SECRETKEYBYTES];
    unsigned char ciphertext_bytes[crypto_kem_xwing_CIPHERTEXTBYTES];
    unsigned char shared[crypto_kem_xwing_SHAREDSECRETBYTES];
    if (!copy_in(env, ciphertext, ciphertext_bytes, crypto_kem_xwing_CIPHERTEXTBYTES) ||
        !copy_in(env, secret_key, secret_key_bytes, crypto_kem_xwing_SECRETKEYBYTES)) {
        return NULL;
    }
    int status = crypto_kem_xwing_dec(shared, ciphertext_bytes, secret_key_bytes);
    sodium_memzero(secret_key_bytes, sizeof secret_key_bytes);
    jbyteArray result = status == 0 ? new_array(env, shared, crypto_kem_xwing_SHAREDSECRETBYTES) : NULL;
    sodium_memzero(shared, sizeof shared);
    return result;
}

static jbyteArray random_bytes(JNIEnv *env, jobject self, jint count) {
    (void) self;
    if (count < 0) {
        throw_argument(env, "negative random byte count");
        return NULL;
    }
    borrowed out = {0};
    if (!borrow_new(env, count, &out)) {
        return NULL;
    }
    randombytes_buf(out.bytes, (size_t) count);
    give_back_result(env, &out);
    return out.array;
}

static const JNINativeMethod HASHING[] = {
    {"blake2b", "(I[B[B)[B", (void *) blake2b},
    {"sha256", "([B)[B", (void *) sha256},
    {"hkdfSha256Extract", "([B[B)[B", (void *) hkdf_sha256_extract},
    {"hkdfSha256Expand", "([B[BI)[B", (void *) hkdf_sha256_expand},
};

static const JNINativeMethod CLASSICAL[] = {
    {"ed25519PublicKey", "([B)[B", (void *) ed25519_public_key},
    {"ed25519Sign", "([B[B)[B", (void *) ed25519_sign},
    {"ed25519Verify", "([B[B[B)Z", (void *) ed25519_verify},
    {"x25519PublicKey", "([B)[B", (void *) x25519_public_key},
    {"x25519", "([B[B)[B", (void *) x25519},
    {"chaCha20Poly1305Seal", "([B[B[B[B)[B", (void *) chacha20poly1305_seal},
    {"chaCha20Poly1305Open", "([B[B[B[B)[B", (void *) chacha20poly1305_open},
};

static const JNINativeMethod KEMS[] = {
    {"mlKem768KeyPair", "([B)[B", (void *) mlkem768_keypair},
    {"mlKem768Encapsulate", "([B[B)[B", (void *) mlkem768_encapsulate},
    {"mlKem768Decapsulate", "([B[B)[B", (void *) mlkem768_decapsulate},
    {"xWingPublicKey", "([B)[B", (void *) xwing_public_key},
    {"xWingEncapsulate", "([B[B)[B", (void *) xwing_encapsulate},
    {"xWingDecapsulate", "([B[B)[B", (void *) xwing_decapsulate},
};

static const JNINativeMethod RANDOM[] = {
    {"randomBytes", "(I)[B", (void *) random_bytes},
};

static int register_natives(JNIEnv *env, const char *name, const JNINativeMethod *methods, jint count) {
    jclass type = (*env)->FindClass(env, name);
    return type != NULL && (*env)->RegisterNatives(env, type, methods, count) == JNI_OK;
}

JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void) reserved;
    JNIEnv *env;
    if ((*vm)->GetEnv(vm, (void **) &env, JNI_VERSION_1_6) != JNI_OK || sodium_init() < 0) {
        return JNI_ERR;
    }
    if (!register_natives(env, SODIUM_PACKAGE "SodiumHashingJni", HASHING, COUNT(HASHING)) ||
        !register_natives(env, SODIUM_PACKAGE "SodiumClassicalJni", CLASSICAL, COUNT(CLASSICAL)) ||
        !register_natives(env, SODIUM_PACKAGE "SodiumKemsJni", KEMS, COUNT(KEMS)) ||
        !register_natives(env, SODIUM_PACKAGE "SodiumRandomJni", RANDOM, COUNT(RANDOM))) {
        return JNI_ERR;
    }
    return JNI_VERSION_1_6;
}
