import { initializeApp } from 'https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js';
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  signOut,
  onAuthStateChanged,
} from 'https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js';
import {
  initializeFirestore,
  getFirestore,
  persistentLocalCache,
  persistentMultipleTabManager,
  persistentSingleTabManager,
} from 'https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js';
import {
  getStorage,
  ref as storageRef,
  uploadBytes,
  getDownloadURL,
} from 'https://www.gstatic.com/firebasejs/10.14.1/firebase-storage.js';

export const FIRESTORE_DATABASE_ID =
  'ai-studio-android-avancewt-a1e8992b-a0a3-412d-a6c0-dc43c85344b5';

let storedWebAppId = '';
try {
  if (typeof localStorage !== 'undefined') {
    storedWebAppId = (localStorage.getItem('avance_wtg_web_app_id') || '').trim();
  }
} catch {
  storedWebAppId = '';
}

export const firebaseConfig = {
  apiKey: 'AIzaSyAJkrxLcbNHCIPUlVoK3DLZFC3ksrFrr0w',
  authDomain: 'gen-lang-client-0744134278.firebaseapp.com',
  projectId: 'gen-lang-client-0744134278',
  storageBucket: 'gen-lang-client-0744134278.firebasestorage.app',
  messagingSenderId: '218102606686',
  ...(storedWebAppId ? { appId: storedWebAppId } : {}),
};

export function isIosStandalone() {
  if (typeof window === 'undefined') return false;
  return (
    window.navigator?.standalone === true ||
    window.matchMedia?.('(display-mode: standalone)').matches === true
  );
}

export function isIosSafari() {
  if (typeof navigator === 'undefined') return false;
  const ua = navigator.userAgent || '';
  return (/iPad|iPhone|iPod/.test(ua) || (ua.includes('Macintosh') && navigator.maxTouchPoints > 1)) && !(typeof window !== 'undefined' && window.MSStream);
}

export const app = initializeApp(firebaseConfig);
export const auth = getAuth(app);
export const storage = getStorage(app);

export async function uploadDispatchBlobToStorage(uid, dispatchId, fileName, blob) {
  const cleanUid = String(uid || '').trim().replace(/[^a-zA-Z0-9_-]/g, '');
  const cleanDispatchId = String(dispatchId || '').trim().replace(/[^a-zA-Z0-9_-]/g, '');
  const cleanFileName = String(fileName || 'archivo')
    .trim()
    .replace(/[^a-zA-Z0-9._-]/g, '_')
    .slice(0, 140) || 'archivo';
  if (!cleanUid || !cleanDispatchId || !blob) {
    throw new Error('Datos inválidos para subir archivo a Firebase Storage.');
  }
  const storagePath = `expenseDispatches/${cleanUid}/${cleanDispatchId}/${cleanFileName}`;
  const ref = storageRef(storage, storagePath);
  const contentType = String(blob.type || '').trim() || 'application/octet-stream';
  await uploadBytes(ref, blob, { contentType });
  const downloadUrl = await getDownloadURL(ref);
  return {
    fileName: cleanFileName,
    storagePath,
    downloadUrl,
    sizeBytes: Number(blob.size) || 0,
  };
}

let dbInstance;
try {
  const useSingleTabCache = isIosSafari() || isIosStandalone();
  dbInstance = initializeFirestore(
    app,
    {
      localCache: persistentLocalCache({
        tabManager: useSingleTabCache
          ? persistentSingleTabManager({ forceOwnership: true })
          : persistentMultipleTabManager(),
      }),
    },
    FIRESTORE_DATABASE_ID
  );
} catch {
  dbInstance = getFirestore(app, FIRESTORE_DATABASE_ID);
}

export const db = dbInstance;

const googleProvider = new GoogleAuthProvider();
googleProvider.setCustomParameters({ prompt: 'select_account' });

export async function signInWithGoogle() {
  // In iOS standalone PWAs, signInWithRedirect can keep the user inside the webview;
  // try popup first and fall back to redirect if blocked.
  try {
    return await signInWithPopup(auth, googleProvider);
  } catch (err) {
    const code = err?.code || '';
    if (
      code === 'auth/popup-blocked' ||
      code === 'auth/operation-not-supported-in-this-environment'
    ) {
      await signInWithRedirect(auth, googleProvider);
      return null;
    }
    throw err;
  }
}

export { getRedirectResult, signOut, onAuthStateChanged };
