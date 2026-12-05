import api from "./AuthService";

// Before launch (see the server's LaunchGate) only admins and early-access accounts
// can use FeatureMe; everyone else sees the countdown. The server decides, so the
// site opens by itself at the launch time without a new deploy.
let state = { status: "checking" }; // checking | open | closed
const listeners = new Set();
const set = (next) => {
  state = next;
  listeners.forEach((l) => l());
};

export const subscribeLaunch = (l) => {
  listeners.add(l);
  return () => listeners.delete(l);
};
export const launchState = () => state;

export async function checkLaunch() {
  try {
    const { data } = await api.get("/launch");
    if (data.open) return set({ status: "open" });
    set({
      status: "closed",
      launchAt: Date.parse(data.launchAt),
      // The server's clock, so a wrong computer clock doesn't change the countdown
      offset: Date.parse(data.now) - Date.now(),
      message: data.message,
    });
  } catch {
    // Can't tell (offline, older server): don't lock anyone out
    set({ status: "open" });
  }
}

/** Any request the server refuses because it isn't open yet shows the countdown */
api.interceptors.response.use(undefined, (error) => {
  const data = error.response?.data;
  if (error.response?.status === 403 && data?.code === "NOT_LAUNCHED" && state.status !== "closed") {
    set({ status: "closed", launchAt: Date.parse(data.launchAt), offset: 0, message: data.error });
  }
  return Promise.reject(error);
});
