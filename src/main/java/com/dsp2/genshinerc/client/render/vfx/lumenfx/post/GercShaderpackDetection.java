package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.guhao.vix.client.compat.oculus.OculusShaderCompat;
import com.kltyton.lumenfx.client.compat.iris.IrisBridge;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;

public final class GercShaderpackDetection {

    public record Detection(
            boolean oculusInstalled,
            boolean irisInstalled,
            boolean shaderpack,
            boolean shadow,
            boolean vix,
            boolean lumen,
            boolean api,
            String provider
    ) {
    }

    private record Api(
            Object instance,
            Method shaderpack,
            Method shadow,
            String provider
    ) {
        boolean query(Method method) {
            if (instance == null || method == null) {
                return false;
            }

            try {
                return Boolean.TRUE.equals(
                        method.invoke(instance)
                );
            } catch (ReflectiveOperationException
                     | RuntimeException
                     | LinkageError error) {
                return false;
            }
        }
    }

    private static final class Holder {

        private static final Api API = find();

        private static Api find() {
            for (String name : new String[]{
                    "net.irisshaders.iris.api.v0.IrisApi",
                    "net.coderbot.iris.api.v0.IrisApi"
            }) {
                try {
                    Class<?> type = Class.forName(name);

                    Object instance =
                            type.getMethod("getInstance")
                                    .invoke(null);

                    if (instance == null) {
                        continue;
                    }

                    return new Api(
                            instance,
                            method(type, "isShaderPackInUse"),
                            method(type, "isRenderingShadowPass"),
                            name
                    );
                } catch (ReflectiveOperationException
                         | RuntimeException
                         | LinkageError ignored) {
                }
            }

            return new Api(
                    null,
                    null,
                    null,
                    "NONE"
            );
        }

        private static Method method(
                Class<?> type,
                String name
        ) {
            try {
                return type.getMethod(name);
            } catch (ReflectiveOperationException
                     | RuntimeException
                     | LinkageError ignored) {
                return null;
            }
        }
    }

    private static volatile Detection last =
            new Detection(
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    "UNOBSERVED"
            );

    private GercShaderpackDetection() {
    }

    private static boolean installed(String id) {
        try {
            return ModList.get().isLoaded(id);
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static boolean vixPack() {
        try {
            return OculusShaderCompat.isShaderPackActive();
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static boolean vixShadow() {
        try {
            return OculusShaderCompat.isShadowPass();
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static boolean lumenPack() {
        try {
            return IrisBridge.isShaderPackInUse();
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static boolean lumenShadow() {
        try {
            return IrisBridge.isRenderingShadowPass();
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    public static boolean shadowPass() {
        return vixShadow()
                || lumenShadow()
                || Holder.API.query(
                        Holder.API.shadow()
                );
    }

    public static Detection inspect() {
        Api api = Holder.API;

        boolean vix = vixPack();
        boolean lumen = lumenPack();

        boolean direct = api.query(
                api.shaderpack()
        );

        Detection result = new Detection(
                installed("oculus"),
                installed("iris"),
                vix || lumen || direct,
                shadowPass(),
                vix,
                lumen,
                direct,
                api.provider()
        );

        last = result;

        return result;
    }

    public static Detection last() {
        return last;
    }

    public static String status() {
        Detection value = last;

        return "oculus=" + value.oculusInstalled()
                + " iris=" + value.irisInstalled()
                + " pack=" + value.shaderpack()
                + " shadow=" + value.shadow()
                + " vix=" + value.vix()
                + " lumen=" + value.lumen()
                + " api=" + value.api()
                + " provider=" + value.provider();
    }
}
