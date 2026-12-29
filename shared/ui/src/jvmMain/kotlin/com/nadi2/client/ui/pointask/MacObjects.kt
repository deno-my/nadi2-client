package com.nadi2.client.ui.pointask

import com.nadi2.client.ui.pages.MacWebView
import com.sun.jna.Native
import com.sun.jna.Pointer

/*
 * Messages to the Mac's own objects, for Point and Ask. Whole numbers go as pointers, which take the same
 * place in a call.
 */

private val o by lazy { Native.load("objc", MacWebView.WebObjC::class.java) }

internal fun cls(name: String): Pointer? = o.objc_getClass(name)
internal fun send(receiver: Pointer?, selector: String): Pointer? = o.objc_msgSend(receiver, o.sel_registerName(selector))
internal fun send(receiver: Pointer?, selector: String, argument: Pointer?): Pointer? = o.objc_msgSend(receiver, o.sel_registerName(selector), argument)
internal fun send(receiver: Pointer?, selector: String, a: Pointer?, b: Pointer?): Pointer? = o.objc_msgSend(receiver, o.sel_registerName(selector), a, b)
internal fun send(receiver: Pointer?, selector: String, a: Pointer?, b: Pointer?, c: Pointer?): Pointer? = o.objc_msgSend(receiver, o.sel_registerName(selector), a, b, c)
internal fun send(receiver: Pointer?, selector: String, flag: Boolean): Pointer? = o.objc_msgSend(receiver, o.sel_registerName(selector), if (flag) 1 else 0)
internal fun number(of: Pointer?): Long = Pointer.nativeValue(of)
