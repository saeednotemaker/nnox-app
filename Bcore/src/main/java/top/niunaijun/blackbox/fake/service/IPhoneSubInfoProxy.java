package top.niunaijun.blackbox.fake.service;

import java.lang.reflect.Method;

import black.android.telephony.BRTelephonyManager;
import top.niunaijun.blackbox.fake.hook.ClassInvocationStub;
import top.niunaijun.blackbox.fake.hook.MethodHook;
import top.niunaijun.blackbox.fake.hook.ProxyMethod;
import top.niunaijun.blackbox.fake.hook.ProxyMethods;
import top.niunaijun.blackbox.utils.MethodParameterUtils;

/**
 * Created by BlackBox on 2022/2/26.
 */
public class IPhoneSubInfoProxy extends ClassInvocationStub {
    public static final String TAG = "IPhoneSubInfoProxy";

    public IPhoneSubInfoProxy() {
        if (BRTelephonyManager.get()._check_sServiceHandleCacheEnabled() != null) {
            BRTelephonyManager.get()._set_sServiceHandleCacheEnabled(true);
        }
        if (BRTelephonyManager.get()._check_getSubscriberInfoService() != null) {
            BRTelephonyManager.get().getSubscriberInfoService();
        }
    }

    @Override
    protected Object getWho() {
        return BRTelephonyManager.get().sIPhoneSubInfo();
    }

    @Override
    protected void inject(Object baseInvocation, Object proxyInvocation) {
        BRTelephonyManager.get()._set_sIPhoneSubInfo(proxyInvocation);
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        MethodParameterUtils.replaceFirstAppPkg(args);
        return super.invoke(proxy, method, args);
    }

    @Override
    public boolean isBadEnv() {
        return false;
    }


    /**
     * Identity getters of the IPhoneSubInfo service. Each method name maps to a Nnox telephony
     * field; when the profile has an entry for it the app sees that value (or null when the
     * field is RESTRICTED), otherwise the previous behaviour is kept.
     */
    @ProxyMethods({
            "getLine1NumberForSubscriber", "getLine1Number",
            "getIccSerialNumberForSubscriber", "getIccSerialNumber",
            "getSubscriberIdForSubscriber", "getSubscriberId",
            "getImeiForSubscriber", "getDeviceId", "getDeviceIdForPhone",
            "getMeidForSubscriber"
    })
    public static class IdentityGetters extends MethodHook {
        private static String keyFor(String name) {
            switch (name) {
                case "getLine1NumberForSubscriber":
                case "getLine1Number":
                    return "phone_number";
                case "getIccSerialNumberForSubscriber":
                case "getIccSerialNumber":
                    return "iccid";
                case "getSubscriberIdForSubscriber":
                case "getSubscriberId":
                    return "subscriber_id";
                case "getMeidForSubscriber":
                    return "meid";
                default:
                    return "imei";
            }
        }

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            String key = keyFor(method.getName());
            if (top.niunaijun.blackbox.app.NnoxDeviceSpoof.telActive(key)) {
                return top.niunaijun.blackbox.app.NnoxDeviceSpoof.telValue(key);
            }
            if ("phone_number".equals(key)) return null; // previous behaviour: never expose the real number
            return method.invoke(who, args);
        }
    }
}
