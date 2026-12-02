package top.niunaijun.blackbox.fake.service.context.providers;

import android.os.IInterface;

import java.lang.reflect.Method;

import black.android.content.BRAttributionSource;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.NnoxDeviceSpoof;
import top.niunaijun.blackbox.fake.hook.ClassInvocationStub;
import top.niunaijun.blackbox.utils.compat.ContextCompat;

/**
 * Created by Milk on 4/8/21.
 * * ∧＿∧
 * (`･ω･∥
 * 丶　つ０
 * しーＪ
 * 此处无Bug
 */
public class SystemProviderStub extends ClassInvocationStub implements BContentProvider {
    private IInterface mBase;

    @Override
    public IInterface wrapper(IInterface contentProviderProxy, String appPkg) {
        mBase = contentProviderProxy;
        injectHook();
        return (IInterface) getProxyInvocation();
    }

    @Override
    protected Object getWho() {
        return mBase;
    }

    @Override
    protected void inject(Object baseInvocation, Object proxyInvocation) {

    }

    @Override
    protected void onBindMethod() {

    }

    @Override
    public boolean isBadEnv() {
        return false;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        if ("asBinder".equals(method.getName())) {
            return method.invoke(mBase, args);
        }
        // Settings.Secure/Global.getString(resolver, "android_id") goes through provider.call(
        // "GET_secure"/"GET_global", "android_id", ...). Answer it from the Nnox profile
        // without any native hook, so it works on every Android version.
        if ("call".equals(method.getName()) && args != null) {
            String override = NnoxDeviceSpoof.androidIdOverride();
            if (override != null) {
                boolean getCall = false;
                boolean isAndroidId = false;
                for (Object a : args) {
                    if (a instanceof String) {
                        String s = (String) a;
                        if ("GET_secure".equals(s) || "GET_global".equals(s)) getCall = true;
                        else if ("android_id".equals(s)) isAndroidId = true;
                    }
                }
                if (getCall && isAndroidId) {
                    android.os.Bundle b = new android.os.Bundle();
                    b.putString("value", override);
                    return b;
                }
            }
        }
        if (args != null && args.length > 0) {
            Object arg = args[0];
            if (arg instanceof String) {
                args[0] = BlackBoxCore.getHostPkg();
            } else if (arg.getClass().getName().equals(BRAttributionSource.getRealClass().getName())) {
                ContextCompat.fixAttributionSourceState(arg, BlackBoxCore.getHostUid());
            }
        }
        return method.invoke(mBase, args);
    }
}
