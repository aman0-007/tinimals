//! JNI entry points for `app.deskpet.core.Engine`. The logic is in `session`.
//!
//! The Kotlin side owns the handle: it passes back only what `create`
//! returned, never after `destroy`, and always from one thread.

pub mod session;

use deskpet_core::{babble, choose, Clock};
use jni::objects::{JByteArray, JClass, JFloatArray, JString};
use jni::sys::{jboolean, jfloat, jlong, jintArray, jshortArray, jstring};
use jni::JNIEnv;
use session::Session;

/// # Safety
/// `handle` must come from `create` and not have been destroyed.
unsafe fn session<'a>(handle: jlong) -> &'a mut Session {
    unsafe { &mut *(handle as *mut Session) }
}

fn java_string(env: &mut JNIEnv, text: &str) -> jstring {
    env.new_string(text).map_or(std::ptr::null_mut(), |s| s.into_raw())
}

type Jni<T> = jni::errors::Result<T>;

#[no_mangle]
pub extern "system" fn Java_app_deskpet_core_Engine_create(
    mut env: JNIEnv,
    _: JClass,
    manifest: JString,
    sheet: JByteArray,
    memory: JString,
    seed: jlong,
    millis: jlong,
    offset: jlong,
) -> jlong {
    let mut make = || -> Result<Session, String> {
        let text = |e: jni::errors::Error| e.to_string();
        let manifest: String = env.get_string(&manifest).map_err(text)?.into();
        let memory: String = env.get_string(&memory).map_err(text)?.into();
        let sheet = env.convert_byte_array(&sheet).map_err(text)?;
        let now = Clock { unix: millis.div_euclid(1000), offset };
        Session::new(&manifest, &sheet, &memory, seed as u64, &now)
    };
    match make() {
        Ok(session) => Box::into_raw(Box::new(session)) as jlong,
        Err(message) => {
            // Fails only if an exception is pending already, which serves as well.
            let _ = env.throw_new("java/lang/IllegalArgumentException", message);
            0
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_deskpet_core_Engine_change(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
    manifest: JString,
    sheet: JByteArray,
) {
    let mut change = || -> Result<(), String> {
        let text = |e: jni::errors::Error| e.to_string();
        let manifest: String = env.get_string(&manifest).map_err(text)?.into();
        let sheet = env.convert_byte_array(&sheet).map_err(text)?;
        unsafe { session(handle) }.change(&manifest, &sheet)
    };
    if let Err(message) = change() {
        let _ = env.throw_new("java/lang/IllegalArgumentException", message);
    }
}

#[no_mangle]
pub extern "system" fn Java_app_deskpet_core_Engine_destroy(_: JNIEnv, _: JClass, handle: jlong) {
    drop(unsafe { Box::from_raw(handle as *mut Session) });
}

#[no_mangle]
pub extern "system" fn Java_app_deskpet_core_Engine_grab(_: JNIEnv, _: JClass, handle: jlong, x: jfloat, y: jfloat) {
    unsafe { session(handle) }.grab(x, y);
}

#[no_mangle]
pub extern "system" fn Java_app_deskpet_core_Engine_drag(_: JNIEnv, _: JClass, handle: jlong, x: jfloat, y: jfloat) {
    unsafe { session(handle) }.drag(x, y);
}

#[no_mangle]
pub extern "system" fn Java_app_deskpet_core_Engine_step(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
    dt: jfloat,
    millis: jlong,
    offset: jlong,
    visible: jboolean,
    out: JFloatArray,
) -> jstring {
    let mut picture = session::Picture::default();
    let news = unsafe { session(handle) }.step(dt, millis, offset, visible != 0, &mut picture);
    if env.set_float_array_region(&out, 0, &picture).is_err() {
        return std::ptr::null_mut();
    }
    news.map_or(std::ptr::null_mut(), |json| java_string(&mut env, &json))
}

#[no_mangle]
pub extern "system" fn Java_app_deskpet_core_Engine_command(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
    json: JString,
    millis: jlong,
    offset: jlong,
) -> jstring {
    let read: Jni<String> = env.get_string(&json).map(Into::into);
    match read {
        Ok(json) => {
            let reply = unsafe { session(handle) }.command(&json, millis, offset);
            java_string(&mut env, &reply)
        }
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_app_deskpet_core_Engine_babble(
    mut env: JNIEnv,
    _: JClass,
    text: JString,
    height: jfloat,
) -> jshortArray {
    let mut make = || -> Jni<jshortArray> {
        let text: String = env.get_string(&text)?.into();
        let samples = babble(&text, height);
        let array = env.new_short_array(samples.len() as i32)?;
        env.set_short_array_region(&array, 0, &samples)?;
        Ok(array.into_raw())
    };
    // Null comes with a pending Java exception.
    make().unwrap_or(std::ptr::null_mut())
}

/// Which of the names, one per line, was meant.
#[no_mangle]
pub extern "system" fn Java_app_deskpet_core_Engine_choose(
    mut env: JNIEnv,
    _: JClass,
    wanted: JString,
    names: JString,
) -> jintArray {
    let mut make = || -> Jni<jintArray> {
        let wanted: String = env.get_string(&wanted)?.into();
        let names: String = env.get_string(&names)?.into();
        let chosen: Vec<i32> = choose(&wanted, &names.split('\n').collect::<Vec<_>>()).iter().map(|&i| i as i32).collect();
        let array = env.new_int_array(chosen.len() as i32)?;
        env.set_int_array_region(&array, 0, &chosen)?;
        Ok(array.into_raw())
    };
    make().unwrap_or(std::ptr::null_mut())
}
