package org.mozilla.geckoview;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.credentials.CreateCredentialException;
import android.credentials.CreateCredentialRequest;
import android.credentials.CreateCredentialResponse;
import android.credentials.CredentialManager;
import android.credentials.CredentialOption;
import android.credentials.GetCredentialException;
import android.credentials.GetCredentialRequest;
import android.credentials.GetCredentialResponse;
import android.os.Build;
import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.util.Log;
import androidx.annotation.RequiresApi;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.mozilla.gecko.GeckoAppShell;
import org.mozilla.gecko.util.GeckoBundle;
import org.mozilla.gecko.util.ThreadUtils;
import org.mozilla.gecko.util.WebAuthnUtils;

/**
 * Pure Android Framework Credential Manager bridge for GeckoView WebAuthn/Passkeys (API 34+),
 * avoiding any Google Play Services (GMS) dependency.
 */
public class WebAuthnTokenManager {
  private static final String LOGTAG = "WebAuthnTokenManager";

  private static final String TYPE_PUBLIC_KEY_CREDENTIAL =
      "androidx.credentials.TYPE_PUBLIC_KEY_CREDENTIAL";
  private static final String BUNDLE_KEY_CLIENT_DATA_HASH =
      "androidx.credentials.BUNDLE_KEY_CLIENT_DATA_HASH";
  private static final String BUNDLE_KEY_REGISTRATION_RESPONSE_JSON =
      "androidx.credentials.BUNDLE_KEY_REGISTRATION_RESPONSE_JSON";
  private static final String BUNDLE_KEY_AUTHENTICATION_RESPONSE_JSON =
      "androidx.credentials.BUNDLE_KEY_AUTHENTICATION_RESPONSE_JSON";
  private static final String BUNDLE_KEY_REQUEST_JSON =
      "androidx.credentials.BUNDLE_KEY_REQUEST_JSON";
  private static final String BUNDLE_KEY_REQUEST_DISPLAY_INFO =
      "androidx.credentials.BUNDLE_KEY_REQUEST_DISPLAY_INFO";
  private static final String BUNDLE_KEY_SUBTYPE =
      "androidx.credentials.BUNDLE_KEY_SUBTYPE";
  private static final String BUNDLE_KEY_USER_DISPLAY_NAME =
      "androidx.credentials.BUNDLE_KEY_USER_DISPLAY_NAME";
  private static final String BUNDLE_KEY_USER_ID =
      "androidx.credentials.BUNDLE_KEY_USER_ID";
  private static final String BUNDLE_VALUE_SUBTYPE_CREATE_PUBLIC_KEY_CREDENTIAL_REQUEST =
      "androidx.credentials.BUNDLE_VALUE_SUBTYPE_CREATE_PUBLIC_KEY_CREDENTIAL_REQUEST";
  private static final String BUNDLE_VALUE_SUBTYPE_GET_PUBLIC_KEY_CREDENTIAL_OPTION =
      "androidx.credentials.BUNDLE_VALUE_SUBTYPE_GET_PUBLIC_KEY_CREDENTIAL_OPTION";
  private static final String BUNDLE_KEY_IS_AUTO_SELECT_ALLOWED =
      "androidx.credentials.BUNDLE_KEY_IS_AUTO_SELECT_ALLOWED";
  private static final String BUNDLE_KEY_PREFER_IMMEDIATELY_AVAILABLE_CREDENTIALS =
      "androidx.credentials.BUNDLE_KEY_PREFER_IMMEDIATELY_AVAILABLE_CREDENTIALS";

  private static volatile WeakReference<Activity> sHostActivity = new WeakReference<>(null);

  WebAuthnTokenManager() {}

  public static void setHostActivity(Activity activity) {
    sHostActivity = new WeakReference<>(activity);
  }

  public static void clearHostActivity(Activity activity) {
    Activity current = sHostActivity.get();
    if (current == null || current == activity) {
      sHostActivity = new WeakReference<>(null);
    }
  }

  private static Context resolveUiContext() {
    Activity activity = sHostActivity.get();
    if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
      return activity;
    }
    return GeckoAppShell.getApplicationContext();
  }

  private static byte[] readByteBuffer(ByteBuffer buffer) {
    if (buffer == null) {
      return new byte[0];
    }
    byte[] bytes = new byte[buffer.remaining()];
    buffer.get(bytes);
    return bytes;
  }

  static String[] extractCreateUserDisplayInfo(String requestJson) {
    if (requestJson == null || requestJson.isEmpty()) {
      return null;
    }
    try {
      JSONObject json = new JSONObject(requestJson);
      JSONObject user = json.optJSONObject("user");
      if (user == null) {
        return null;
      }
      return new String[] {user.optString("id"), user.optString("displayName")};
    } catch (JSONException e) {
      return null;
    }
  }

  static Boolean shouldAutoSelectGetAssertion(String requestJson) {
    if (requestJson == null || requestJson.isEmpty()) {
      return null;
    }
    try {
      JSONObject json = new JSONObject(requestJson);
      JSONArray allowCredentials = json.optJSONArray("allowCredentials");
      return allowCredentials != null && allowCredentials.length() > 0;
    } catch (JSONException e) {
      return null;
    }
  }

  static Bundle buildCreateRequestBundle(byte[] clientDataHash, String requestJson) {
    if (requestJson == null || clientDataHash == null) {
      return null;
    }
    String[] userInfo = extractCreateUserDisplayInfo(requestJson);
    if (userInfo == null) {
      return null;
    }

    Bundle displayInfo = new Bundle();
    displayInfo.putCharSequence(BUNDLE_KEY_USER_ID, userInfo[0]);
    displayInfo.putString(BUNDLE_KEY_USER_DISPLAY_NAME, userInfo[1]);

    Bundle bundle = new Bundle();
    bundle.putString(BUNDLE_KEY_REQUEST_JSON, requestJson);
    bundle.putByteArray(BUNDLE_KEY_CLIENT_DATA_HASH, clientDataHash);
    bundle.putBundle(BUNDLE_KEY_REQUEST_DISPLAY_INFO, displayInfo);
    bundle.putString(
        BUNDLE_KEY_SUBTYPE, BUNDLE_VALUE_SUBTYPE_CREATE_PUBLIC_KEY_CREDENTIAL_REQUEST);
    bundle.putBoolean(BUNDLE_KEY_PREFER_IMMEDIATELY_AVAILABLE_CREDENTIALS, false);
    bundle.putBoolean(BUNDLE_KEY_IS_AUTO_SELECT_ALLOWED, false);
    return bundle;
  }

  static Bundle buildGetRequestBundle(byte[] clientDataHash, String requestJson) {
    if (requestJson == null || clientDataHash == null) {
      return null;
    }
    Boolean autoSelectAllowed = shouldAutoSelectGetAssertion(requestJson);
    if (autoSelectAllowed == null) {
      return null;
    }

    Bundle bundle = new Bundle();
    bundle.putString(BUNDLE_KEY_REQUEST_JSON, requestJson);
    bundle.putByteArray(BUNDLE_KEY_CLIENT_DATA_HASH, clientDataHash);
    bundle.putBoolean(BUNDLE_KEY_IS_AUTO_SELECT_ALLOWED, autoSelectAllowed);
    bundle.putString(BUNDLE_KEY_SUBTYPE, BUNDLE_VALUE_SUBTYPE_GET_PUBLIC_KEY_CREDENTIAL_OPTION);
    return bundle;
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private static GeckoResult webAuthnMakeCredential(
      GeckoBundle credentialBundle,
      ByteBuffer userId,
      ByteBuffer challenge,
      Object[] idList,
      ByteBuffer idListBuffer,
      GeckoBundle authenticatorSelection,
      GeckoBundle extensions,
      int[] algList,
      ByteBuffer clientDataHash,
      String requestJson) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      return GeckoResult.fromException(new WebAuthnUtils.Exception("NOT_SUPPORTED_ERR"));
    }

    final byte[] clientDataHashBytes;
    try {
      clientDataHashBytes = readByteBuffer(clientDataHash);
    } catch (RuntimeException e) {
      Log.w(LOGTAG, "Couldn't extract clientDataHash bytes", e);
      return GeckoResult.fromException(new WebAuthnUtils.Exception("UNKNOWN_ERR"));
    }

    final String origin = credentialBundle != null ? credentialBundle.getString("origin") : null;
    if (origin == null || origin.isEmpty() || requestJson == null || requestJson.isEmpty()) {
      return GeckoResult.fromException(new WebAuthnUtils.Exception("NOT_SUPPORTED_ERR"));
    }

    final GeckoResult<WebAuthnUtils.MakeCredentialResponse> result = new GeckoResult<>();
    ThreadUtils.runOnUiThread(
        () -> Api34CredentialBridge.makeCredential(origin, clientDataHashBytes, requestJson, result));
    return result;
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private static GeckoResult webAuthnGetAssertion(
      ByteBuffer challenge,
      Object[] idList,
      ByteBuffer idListBuffer,
      GeckoBundle credentialBundle,
      GeckoBundle extensions,
      ByteBuffer clientDataHash,
      String requestJson) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      return GeckoResult.fromException(new WebAuthnUtils.Exception("NOT_SUPPORTED_ERR"));
    }

    final byte[] clientDataHashBytes;
    try {
      clientDataHashBytes = readByteBuffer(clientDataHash);
    } catch (RuntimeException e) {
      Log.w(LOGTAG, "Couldn't extract clientDataHash bytes", e);
      return GeckoResult.fromException(new WebAuthnUtils.Exception("UNKNOWN_ERR"));
    }

    final String origin = credentialBundle != null ? credentialBundle.getString("origin") : null;
    if (origin == null || origin.isEmpty() || requestJson == null || requestJson.isEmpty()) {
      return GeckoResult.fromException(new WebAuthnUtils.Exception("NOT_SUPPORTED_ERR"));
    }

    final GeckoResult<WebAuthnUtils.GetAssertionResponse> result = new GeckoResult<>();
    ThreadUtils.runOnUiThread(
        () -> Api34CredentialBridge.getAssertion(origin, clientDataHashBytes, requestJson, result));
    return result;
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private static GeckoResult webAuthnIsUserVerifyingPlatformAuthenticatorAvailable() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      return GeckoResult.fromValue(Boolean.FALSE);
    }
    return GeckoResult.fromValue(Api34CredentialBridge.isAvailable(GeckoAppShell.getApplicationContext()));
  }

  @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
  private static final class Api34CredentialBridge {
    static boolean isAvailable(Context context) {
      if (context == null) {
        return false;
      }
      if (!context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CREDENTIALS)) {
        return false;
      }
      return context.getSystemService(CredentialManager.class) != null;
    }

    static void makeCredential(
        String origin,
        byte[] clientDataHash,
        String requestJson,
        GeckoResult<WebAuthnUtils.MakeCredentialResponse> result) {
      Context context = resolveUiContext();
      if (context == null || !isAvailable(context)) {
        result.completeExceptionally(new WebAuthnUtils.Exception("NOT_SUPPORTED_ERR"));
        return;
      }

      Bundle requestBundle = buildCreateRequestBundle(clientDataHash, requestJson);
      if (requestBundle == null) {
        result.completeExceptionally(new WebAuthnUtils.Exception("UNKNOWN_ERR"));
        return;
      }

      CredentialManager credentialManager = context.getSystemService(CredentialManager.class);
      if (credentialManager == null) {
        result.completeExceptionally(new WebAuthnUtils.Exception("UNKNOWN_ERR"));
        return;
      }

      CreateCredentialRequest request =
          new CreateCredentialRequest.Builder(
                  TYPE_PUBLIC_KEY_CREDENTIAL, requestBundle, requestBundle)
              .setAlwaysSendAppInfoToProvider(true)
              .setOrigin(origin)
              .build();

      AtomicBoolean completed = new AtomicBoolean(false);
      try {
        credentialManager.createCredential(
            context,
            request,
            null,
            context.getMainExecutor(),
            new OutcomeReceiver<CreateCredentialResponse, CreateCredentialException>() {
              @Override
              public void onResult(CreateCredentialResponse response) {
                if (!completed.compareAndSet(false, true)) return;
                String json =
                    response.getData().getString(BUNDLE_KEY_REGISTRATION_RESPONSE_JSON);
                if (json == null) {
                  result.completeExceptionally(new WebAuthnUtils.Exception("DATA_ERR"));
                  return;
                }
                try {
                  result.complete(WebAuthnUtils.getMakeCredentialResponse(json));
                } catch (IllegalArgumentException | JSONException e) {
                  Log.e(LOGTAG, "Couldn't parse passkey registration JSON", e);
                  result.completeExceptionally(new WebAuthnUtils.Exception("DATA_ERR"));
                }
              }

              @Override
              public void onError(CreateCredentialException e) {
                if (!completed.compareAndSet(false, true)) return;
                String errorType = e.getType();
                if (CreateCredentialException.TYPE_USER_CANCELED.equals(errorType)) {
                  result.completeExceptionally(new WebAuthnUtils.Exception("ABORT_ERR"));
                } else {
                  Log.w(LOGTAG, "CredentialManager createCredential error: " + errorType, e);
                  result.completeExceptionally(new WebAuthnUtils.Exception("UNKNOWN_ERR"));
                }
              }
            });
      } catch (SecurityException e) {
        Log.w(LOGTAG, "Missing CREDENTIAL_MANAGER_SET_ORIGIN permission", e);
        result.completeExceptionally(new WebAuthnUtils.Exception("NOT_SUPPORTED_ERR"));
      } catch (Exception e) {
        Log.w(LOGTAG, "Failed to invoke CredentialManager.createCredential", e);
        result.completeExceptionally(new WebAuthnUtils.Exception("UNKNOWN_ERR"));
      }
    }

    static void getAssertion(
        String origin,
        byte[] clientDataHash,
        String requestJson,
        GeckoResult<WebAuthnUtils.GetAssertionResponse> result) {
      Context context = resolveUiContext();
      if (context == null || !isAvailable(context)) {
        result.completeExceptionally(new WebAuthnUtils.Exception("NOT_SUPPORTED_ERR"));
        return;
      }

      Bundle requestBundle = buildGetRequestBundle(clientDataHash, requestJson);
      if (requestBundle == null) {
        result.completeExceptionally(new WebAuthnUtils.Exception("UNKNOWN_ERR"));
        return;
      }

      CredentialManager credentialManager = context.getSystemService(CredentialManager.class);
      if (credentialManager == null) {
        result.completeExceptionally(new WebAuthnUtils.Exception("UNKNOWN_ERR"));
        return;
      }

      CredentialOption option =
          new CredentialOption.Builder(TYPE_PUBLIC_KEY_CREDENTIAL, requestBundle, requestBundle)
              .build();
      GetCredentialRequest request =
          new GetCredentialRequest.Builder(requestBundle)
              .addCredentialOption(option)
              .setAlwaysSendAppInfoToProvider(true)
              .setOrigin(origin)
              .build();

      AtomicBoolean completed = new AtomicBoolean(false);
      try {
        credentialManager.getCredential(
            context,
            request,
            null,
            context.getMainExecutor(),
            new OutcomeReceiver<GetCredentialResponse, GetCredentialException>() {
              @Override
              public void onResult(GetCredentialResponse response) {
                if (!completed.compareAndSet(false, true)) return;
                String json =
                    response
                        .getCredential()
                        .getData()
                        .getString(BUNDLE_KEY_AUTHENTICATION_RESPONSE_JSON);
                if (json == null) {
                  result.completeExceptionally(new WebAuthnUtils.Exception("DATA_ERR"));
                  return;
                }
                try {
                  result.complete(WebAuthnUtils.getGetAssertionResponse(json));
                } catch (IllegalArgumentException | JSONException e) {
                  Log.e(LOGTAG, "Couldn't parse passkey assertion JSON", e);
                  result.completeExceptionally(new WebAuthnUtils.Exception("DATA_ERR"));
                }
              }

              @Override
              public void onError(GetCredentialException e) {
                if (!completed.compareAndSet(false, true)) return;
                String errorType = e.getType();
                if (GetCredentialException.TYPE_USER_CANCELED.equals(errorType)) {
                  result.completeExceptionally(new WebAuthnUtils.Exception("ABORT_ERR"));
                } else if (GetCredentialException.TYPE_NO_CREDENTIAL.equals(errorType)) {
                  result.completeExceptionally(new WebAuthnUtils.Exception("NOT_ALLOWED_ERR"));
                } else {
                  Log.w(LOGTAG, "CredentialManager getCredential error: " + errorType, e);
                  result.completeExceptionally(new WebAuthnUtils.Exception("UNKNOWN_ERR"));
                }
              }
            });
      } catch (SecurityException e) {
        Log.w(LOGTAG, "Missing CREDENTIAL_MANAGER_SET_ORIGIN permission", e);
        result.completeExceptionally(new WebAuthnUtils.Exception("NOT_SUPPORTED_ERR"));
      } catch (Exception e) {
        Log.w(LOGTAG, "Failed to invoke CredentialManager.getCredential", e);
        result.completeExceptionally(new WebAuthnUtils.Exception("UNKNOWN_ERR"));
      }
    }
  }
}
