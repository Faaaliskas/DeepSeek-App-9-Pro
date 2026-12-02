package com.falisk.deepseekcompanion;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

public class HookReceiver extends BroadcastReceiver {
    public static final String ACTION_HOOK_DATA = "com.falisk.deepseekcompanion.ACTION_HOOK_DATA";
    public static final String ACTION_STATE_CHANGED = "com.falisk.deepseekcompanion.ACTION_STATE_CHANGED";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            KeepAliveService.start(context);
            return;
        }
        if (ACTION_HOOK_DATA.equals(action)) {
            DeepSeekRepository repo = DeepSeekRepository.get(context);
            boolean alive = intent.getBooleanExtra("hook_alive", false);
            long ts = intent.getLongExtra("timestamp", System.currentTimeMillis());
            String token = intent.getStringExtra("bearer_token");
            Bundle headers = intent.getBundleExtra("headers");
            repo.updateHookContext(alive, ts, token, headers);
            KeepAliveService.start(context);

            Intent uiUpdate = new Intent(ACTION_STATE_CHANGED);
            uiUpdate.setPackage(context.getPackageName());
            context.sendBroadcast(uiUpdate);
        }
    }
}
