//! Minimal, zero-dependency, UTF-16-safe JNI helpers verified against `jni.h`.
//!
//! Uses `NewString` / `GetStringChars` / `GetStringLength` / `ReleaseStringChars`
//! (standard UTF-16) instead of Modified UTF-8 so CJK labels and emoji survive
//! JNI calls with zero corruption.

use core::ffi::c_void;

pub type JEnv = *mut *const *const c_void;
pub type JClass = *mut c_void;
pub type JString = *mut c_void;
pub type JByteArray = *mut c_void;
pub type JSize = i32;
pub type JInt = i32;
pub type JLong = i64;
pub type JBoolean = u8;

// Verified indices into struct JNINativeInterface_ (jni.h)
const IDX_NEW_STRING: usize = 163;
const IDX_GET_STRING_LENGTH: usize = 164;
const IDX_GET_STRING_CHARS: usize = 165;
const IDX_RELEASE_STRING_CHARS: usize = 166;
const IDX_GET_ARRAY_LENGTH: usize = 171;
const IDX_NEW_BYTE_ARRAY: usize = 176;
const IDX_GET_BYTE_ARRAY_REGION: usize = 200;
const IDX_SET_BYTE_ARRAY_REGION: usize = 208;

#[inline]
unsafe fn vtable(env: JEnv) -> *const *const c_void {
    *env
}

/// Converts a Java `String` into a Rust `String` via UTF-16.
///
/// # Safety
/// `env` must be a valid JNIEnv pointer for the current thread.
pub unsafe fn jstring_to_string(env: JEnv, s: JString) -> String {
    if env.is_null() || s.is_null() {
        return String::new();
    }
    let vt = vtable(env);
    let get_len: unsafe extern "system" fn(JEnv, JString) -> JSize =
        core::mem::transmute(*vt.add(IDX_GET_STRING_LENGTH));
    let get_chars: unsafe extern "system" fn(JEnv, JString, *mut JBoolean) -> *const u16 =
        core::mem::transmute(*vt.add(IDX_GET_STRING_CHARS));
    let rel_chars: unsafe extern "system" fn(JEnv, JString, *const u16) =
        core::mem::transmute(*vt.add(IDX_RELEASE_STRING_CHARS));

    let len = get_len(env, s);
    if len <= 0 {
        return String::new();
    }
    let mut is_copy: JBoolean = 0;
    let ptr = get_chars(env, s, &mut is_copy);
    if ptr.is_null() {
        return String::new();
    }
    let slice = core::slice::from_raw_parts(ptr, len as usize);
    let out = String::from_utf16_lossy(slice);
    rel_chars(env, s, ptr);
    out
}

/// Allocates a Java `String` from a Rust `&str` via UTF-16.
///
/// # Safety
/// `env` must be a valid JNIEnv pointer for the current thread.
pub unsafe fn string_to_jstring(env: JEnv, s: &str) -> JString {
    if env.is_null() {
        return core::ptr::null_mut();
    }
    let vt = vtable(env);
    let new_str: unsafe extern "system" fn(JEnv, *const u16, JSize) -> JString =
        core::mem::transmute(*vt.add(IDX_NEW_STRING));
    let utf16: Vec<u16> = s.encode_utf16().collect();
    new_str(env, utf16.as_ptr(), utf16.len() as JSize)
}

/// Copies a Java `byte[]` into a Rust `Vec<u8>`.
///
/// # Safety
/// `env` must be a valid JNIEnv pointer for the current thread.
pub unsafe fn jbytes_to_vec(env: JEnv, arr: JByteArray) -> Vec<u8> {
    if env.is_null() || arr.is_null() {
        return Vec::new();
    }
    let vt = vtable(env);
    let get_len: unsafe extern "system" fn(JEnv, JByteArray) -> JSize =
        core::mem::transmute(*vt.add(IDX_GET_ARRAY_LENGTH));
    let get_region: unsafe extern "system" fn(JEnv, JByteArray, JSize, JSize, *mut i8) =
        core::mem::transmute(*vt.add(IDX_GET_BYTE_ARRAY_REGION));

    let len = get_len(env, arr);
    if len <= 0 {
        return Vec::new();
    }
    let mut buf = vec![0u8; len as usize];
    get_region(env, arr, 0, len, buf.as_mut_ptr() as *mut i8);
    buf
}

/// Allocates a Java `byte[]` from a Rust byte slice.
///
/// # Safety
/// `env` must be a valid JNIEnv pointer for the current thread.
pub unsafe fn slice_to_jbytes(env: JEnv, data: &[u8]) -> JByteArray {
    if env.is_null() {
        return core::ptr::null_mut();
    }
    let vt = vtable(env);
    let new_arr: unsafe extern "system" fn(JEnv, JSize) -> JByteArray =
        core::mem::transmute(*vt.add(IDX_NEW_BYTE_ARRAY));
    let set_region: unsafe extern "system" fn(JEnv, JByteArray, JSize, JSize, *const i8) =
        core::mem::transmute(*vt.add(IDX_SET_BYTE_ARRAY_REGION));

    let arr = new_arr(env, data.len() as JSize);
    if !arr.is_null() && !data.is_empty() {
        set_region(env, arr, 0, data.len() as JSize, data.as_ptr() as *const i8);
    }
    arr
}
