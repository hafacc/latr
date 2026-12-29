import { googleClientId } from "./firebase";

const GIS_URL = "https://accounts.google.com/gsi/client";

type TokenResponse = {
  access_token?: string;
  error?: string;
  error_description?: string;
};

type TokenClientConfig = {
  client_id: string;
  scope: string;
  callback: (response: TokenResponse) => void;
  error_callback: (error: { type: string; message?: string }) => void;
};

type GoogleAccounts = {
  oauth2: {
    initTokenClient: (config: TokenClientConfig) => {
      requestAccessToken: () => void;
    };
  };
};

let loading: Promise<GoogleAccounts> | null = null;

function loaded(): GoogleAccounts | undefined {
  return (window as { google?: { accounts?: GoogleAccounts } }).google
    ?.accounts;
}

function loadIdentityServices(): Promise<GoogleAccounts> {
  const existing = loaded();
  if (existing) return Promise.resolve(existing);
  loading ??= new Promise((resolve, reject) => {
    const script = document.createElement("script");
    script.src = GIS_URL;
    script.async = true;
    script.onload = () => {
      const accounts = loaded();
      if (accounts) resolve(accounts);
      else reject(new Error("Google sign-in did not load."));
    };
    script.onerror = () => {
      loading = null;
      reject(new Error("Couldn't reach Google to sign in."));
    };
    document.head.append(script);
  });
  return loading;
}

/** The user closed Google's popup or declined. */
export class SignInCanceled extends Error {}

/** Starts loading Google's sign-in script, so the popup can open inside the tap that asks for it. */
export function preloadGoogleSignIn(): void {
  void loadIdentityServices().catch(() => {});
}

/** Asks Google, in a popup, for an access token to latr's client with the account's id, email and profile. */
export async function requestGoogleAccessToken(): Promise<string> {
  const accounts = await loadIdentityServices();
  return new Promise((resolve, reject) => {
    const client = accounts.oauth2.initTokenClient({
      client_id: googleClientId,
      scope: "openid email profile",
      callback: (response) => {
        if (response.access_token) resolve(response.access_token);
        else if (response.error === "access_denied") {
          reject(new SignInCanceled(response.error));
        } else {
          reject(new Error(response.error_description ?? response.error));
        }
      },
      error_callback: (error) => {
        if (error.type === "popup_closed") {
          reject(new SignInCanceled(error.type));
        } else {
          reject(new Error(error.message ?? error.type));
        }
      },
    });
    client.requestAccessToken();
  });
}
