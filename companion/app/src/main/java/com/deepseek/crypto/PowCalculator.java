package com.deepseek.crypto;

public final class PowCalculator {
    public static final PowCalculator INSTANCE = new PowCalculator();

    static {
        System.loadLibrary("rscrypto");
    }

    private PowCalculator() {}

    private native long nativeCalculateDeepSeekHashV1Pow(String base, String challenge, long difficulty);

    public long calculate(String prefix, String challenge, long difficulty) {
        return nativeCalculateDeepSeekHashV1Pow(prefix, challenge, difficulty);
    }
}
