import DateTimePicker from '@react-native-community/datetimepicker';
import * as SecureStore from 'expo-secure-store';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useMemo, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  KeyboardTypeOptions,
  Modal,
  Platform,
  Pressable,
  SafeAreaView,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';
import type { ReactNode } from 'react';
import { ApiError, BackhaulinApi, Credentials, Identity } from './src/api';

type Load = {
  id: string;
  origin: string;
  destination: string;
  description: string;
  freightType: string;
  equipment: string;
  status: string;
  requestedRate: number;
  weightKg: number;
  rejectionReason?: string;
  pickupAt?: string;
  deliverBy?: string;
};

type Offer = {
  id: string;
  offeredRate: number;
  counterRate?: number | null;
  expiresAt: string;
  status: string;
};

type DispatchSuggestion = {
  loadId: string;
  emptyLegId: string;
  courierId: string;
  origin: string;
  destination: string;
  requestedRate: number;
  laneMinimumRate: number;
  suggestedRate: number;
  pickupAt: string;
  availableAt: string;
  score: number;
  offerRequirements: string[];
};

type OfferDraft = {
  offeredRate: string;
  plannedWorkHours: string;
  expectedElapsedHours: string;
  routeAccessReference: string;
};

const SESSION_KEY = 'backhaulin.mobile.session';
const ADDRESS_KEY = 'backhaulin.mobile.server';
const colors = {
  ink: '#18334a',
  muted: '#64788a',
  teal: '#087f78',
  tealDark: '#066861',
  canvas: '#f3f6f7',
  white: '#ffffff',
  line: '#dce5e8',
  pale: '#e8f4f2',
  red: '#a43e36',
  paleRed: '#fbefed',
  navy: '#102a43',
};

const emptyLoadForm = {
  description: '',
  freightType: 'General palletised',
  equipment: 'Curtainsider / tautliner',
  temperatureC: '',
  palletCount: '1',
  origin: '',
  destination: '',
  weightKg: '',
  heightCm: '',
  widthCm: '',
  lengthCm: '',
  requestedRate: '',
  dangerousGoodsClass: '',
};

const initialDates = () => {
  const now = Date.now();
  return {
    pickupAt: new Date(now + 2 * 60 * 60 * 1000),
    pickupWindowEnd: new Date(now + 3 * 60 * 60 * 1000),
    deliveryWindowStart: new Date(now + 5 * 60 * 60 * 1000),
    deliverBy: new Date(now + 7 * 60 * 60 * 1000),
  };
};

function Field({
  label,
  value,
  onChangeText,
  placeholder,
  keyboardType,
  multiline = false,
  secureTextEntry = false,
  autoCapitalize = 'sentences',
}: {
  label: string;
  value: string;
  onChangeText: (value: string) => void;
  placeholder?: string;
  keyboardType?: KeyboardTypeOptions;
  multiline?: boolean;
  secureTextEntry?: boolean;
  autoCapitalize?: 'none' | 'sentences' | 'words' | 'characters';
}) {
  return (
    <View style={styles.field}>
      <Text style={styles.fieldLabel}>{label}</Text>
      <TextInput
        accessibilityLabel={label}
        autoCapitalize={autoCapitalize}
        keyboardType={keyboardType}
        multiline={multiline}
        onChangeText={onChangeText}
        placeholder={placeholder}
        placeholderTextColor="#91a0ad"
        secureTextEntry={secureTextEntry}
        style={[styles.input, multiline && styles.multilineInput]}
        value={value}
      />
    </View>
  );
}

function ActionButton({
  label,
  onPress,
  quiet = false,
  disabled = false,
}: {
  label: string;
  onPress: () => void;
  quiet?: boolean;
  disabled?: boolean;
}) {
  return (
    <Pressable
      accessibilityRole="button"
      disabled={disabled}
      onPress={onPress}
      style={[styles.button, quiet && styles.quietButton, disabled && styles.disabledButton]}
    >
      <Text style={[styles.buttonText, quiet && styles.quietButtonText]}>{label}</Text>
    </Pressable>
  );
}

function CheckRow({
  label,
  value,
  onChange,
}: {
  label: string;
  value: boolean;
  onChange: (value: boolean) => void;
}) {
  return (
    <Pressable accessibilityRole="checkbox" accessibilityState={{ checked: value }} onPress={() => onChange(!value)} style={styles.checkRow}>
      <View style={[styles.checkbox, value && styles.checkboxChecked]}>
        {value ? <Text style={styles.checkmark}>✓</Text> : null}
      </View>
      <Text style={styles.checkText}>{label}</Text>
    </Pressable>
  );
}

function Card({ children }: { children: ReactNode }) {
  return <View style={styles.card}>{children}</View>;
}

function SectionTitle({ title, count }: { title: string; count?: number }) {
  return (
    <View style={styles.sectionTitleRow}>
      <Text style={styles.sectionTitle}>{title}</Text>
      {count !== undefined ? <Text style={styles.count}>{count}</Text> : null}
    </View>
  );
}

function displayDate(value?: string) {
  if (!value) return null;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

export default function App() {
  const [server, setServer] = useState('');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [accountName, setAccountName] = useState('');
  const [registerName, setRegisterName] = useState('');
  const [registerMode, setRegisterMode] = useState(false);
  const [identity, setIdentity] = useState<Identity | null>(null);
  const [api, setApi] = useState<BackhaulinApi | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState('');
  const [noticeError, setNoticeError] = useState(false);
  const [tab, setTab] = useState('');
  const [loads, setLoads] = useState<Load[]>([]);
  const [offers, setOffers] = useState<Offer[]>([]);
  const [reviewLoads, setReviewLoads] = useState<Load[]>([]);
  const [openLoads, setOpenLoads] = useState<Load[]>([]);
  const [activeOffers, setActiveOffers] = useState<Offer[]>([]);
  const [suggestions, setSuggestions] = useState<DispatchSuggestion[]>([]);
  const [loadForm, setLoadForm] = useState(emptyLoadForm);
  const [dates, setDates] = useState(initialDates);
  const [dangerousGoods, setDangerousGoods] = useState(false);
  const [massAccurate, setMassAccurate] = useState(false);
  const [scheduleSafe, setScheduleSafe] = useState(false);
  const [primaryDutyAcknowledged, setPrimaryDutyAcknowledged] = useState(false);
  const [picker, setPicker] = useState<keyof ReturnType<typeof initialDates> | null>(null);
  const [pickerDate, setPickerDate] = useState(new Date());
  const [work24, setWork24] = useState('');
  const [work7, setWork7] = useState('');
  const [restHours, setRestHours] = useState('');
  const [diaryReference, setDiaryReference] = useState('');
  const [fitToDrive, setFitToDrive] = useState(false);

  const apiFor = (base: string, credentials: Credentials) => new BackhaulinApi(base, credentials);
  const roleTitle = useMemo(() => {
    if (!identity) return '';
    return {
      ADMIN: 'Administrator',
      DISPATCHER: 'Dispatch',
      CUSTOMER: 'Shipper',
      COURIER: 'Driver',
    }[identity.role];
  }, [identity]);

  const showNotice = (message: string, error = false) => {
    setNotice(message);
    setNoticeError(error);
  };

  const loadWorkspace = async (client: BackhaulinApi, role: Identity['role']) => {
    if (role === 'CUSTOMER') {
      const [mine, myOffers] = await Promise.all([
        client.request<Load[]>('/api/backhaul/loads/mine'),
        client.request<Offer[]>('/api/backhaul/offers/mine'),
      ]);
      setLoads(mine);
      setOffers(myOffers);
    } else if (role === 'ADMIN' || role === 'DISPATCHER') {
      const [pending, open, currentOffers, matches] = await Promise.all([
        client.request<Load[]>('/api/backhaul/loads/review'),
        client.request<Load[]>('/api/backhaul/loads'),
        client.request<Offer[]>('/api/backhaul/offers'),
        client.request<DispatchSuggestion[]>('/api/backhaul/offers/suggestions'),
      ]);
      setReviewLoads(pending);
      setOpenLoads(open);
      setActiveOffers(currentOffers);
      setSuggestions(matches);
    }
  };

  useEffect(() => {
    let mounted = true;
    const restore = async () => {
      try {
        const [savedSession, savedAddress] = await Promise.all([
          SecureStore.getItemAsync(SESSION_KEY),
          SecureStore.getItemAsync(ADDRESS_KEY),
        ]);
        if (!mounted) return;
        if (savedAddress) setServer(savedAddress);
        if (savedSession) {
          const saved = JSON.parse(savedSession) as Credentials & { server: string };
          setServer(saved.server);
          setUsername(saved.username);
          const client = apiFor(saved.server, saved);
          const me = await client.getIdentity();
          if (!mounted) return;
          setIdentity(me);
          setAccountName(me.name || me.username);
          setApi(client);
          setTab(me.role === 'CUSTOMER' ? 'Freight' : me.role === 'COURIER' ? 'Availability' : 'Review');
          await loadWorkspace(client, me.role);
        }
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) {
          await SecureStore.deleteItemAsync(SESSION_KEY);
        } else if (error instanceof Error && error.message) {
          showNotice(error.message, true);
        }
      } finally {
        if (mounted) setLoading(false);
      }
    };
    void restore();
    return () => {
      mounted = false;
    };
  }, []);

  const signIn = async (register = false) => {
    if (!server.trim() || !username.trim() || !password) {
      showNotice('Enter the server address, username/email, and password.', true);
      return;
    }
    const normalizedServer = server.trim().replace(/\/+$/, '');
    if (!/^https?:\/\/\S+$/i.test(normalizedServer)) {
      showNotice('Use a full server address beginning with https:// (or http:// on a trusted local network).', true);
      return;
    }
    setBusy(true);
    showNotice('');
    try {
      const client = apiFor(normalizedServer, { username: username.trim(), password });
      if (register) {
        await client.registerShipper(registerName.trim(), username.trim(), password);
      }
      const me = await client.getIdentity();
      await Promise.all([
        SecureStore.setItemAsync(SESSION_KEY, JSON.stringify({
          server: normalizedServer,
          username: username.trim(),
          password,
        })),
        SecureStore.setItemAsync(ADDRESS_KEY, normalizedServer),
      ]);
      setIdentity(me);
      setAccountName(me.name || me.username);
      setApi(client);
      setPassword('');
      setTab(me.role === 'CUSTOMER' ? 'Freight' : me.role === 'COURIER' ? 'Availability' : 'Review');
      await loadWorkspace(client, me.role);
    } catch (error) {
      showNotice(error instanceof Error ? error.message : 'Sign-in failed.', true);
    } finally {
      setBusy(false);
    }
  };

  const refresh = async () => {
    if (!api || !identity) return;
    setBusy(true);
    try {
      await loadWorkspace(api, identity.role);
      showNotice('Your workspace is up to date.');
    } catch (error) {
      showNotice(error instanceof Error ? error.message : 'Could not refresh the workspace.', true);
    } finally {
      setBusy(false);
    }
  };

  const signOut = async () => {
    await SecureStore.deleteItemAsync(SESSION_KEY);
    setIdentity(null);
    setApi(null);
    setLoads([]);
    setOffers([]);
    setReviewLoads([]);
    setOpenLoads([]);
    setActiveOffers([]);
    setSuggestions([]);
    setNotice('');
    setRegisterMode(false);
  };

  const postLoad = async () => {
    if (!api) return;
    const requiredNumbers = ['palletCount', 'weightKg', 'heightCm', 'widthCm', 'lengthCm', 'requestedRate'];
    if (requiredNumbers.some((key) => {
      const rawValue = loadForm[key as keyof typeof loadForm];
      const value = Number(rawValue);
      return !rawValue.trim() || !Number.isFinite(value) || value < 0;
    })
      || Number(loadForm.palletCount) < 1
      || !Number.isInteger(Number(loadForm.palletCount))
      || ['weightKg', 'heightCm', 'widthCm', 'lengthCm'].some((key) => Number(loadForm[key as keyof typeof loadForm]) <= 0)) {
      showNotice('Enter valid pallet, freight dimension, weight, and rate values.', true);
      return;
    }
    if (dangerousGoods && !loadForm.dangerousGoodsClass.trim()) {
      showNotice('Enter the dangerous-goods class or UN number.', true);
      return;
    }
    if (loadForm.temperatureC.trim() && !Number.isFinite(Number(loadForm.temperatureC))) {
      showNotice('Enter a valid temperature requirement.', true);
      return;
    }
    if (!loadForm.description.trim() || !loadForm.origin.trim() || !loadForm.destination.trim()) {
      showNotice('Add a freight description, pickup location, and delivery location.', true);
      return;
    }
    if (!massAccurate || !scheduleSafe || !primaryDutyAcknowledged) {
      showNotice('Confirm all three Chain of Responsibility declarations before posting.', true);
      return;
    }
    if (!(dates.pickupAt < dates.pickupWindowEnd
      && dates.pickupWindowEnd <= dates.deliveryWindowStart
      && dates.deliveryWindowStart < dates.deliverBy)) {
      showNotice('Set the pickup and delivery windows in chronological order.', true);
      return;
    }
    if (dates.pickupAt <= new Date()) {
      showNotice('Pickup time must be in the future.', true);
      return;
    }
    setBusy(true);
    try {
      const created = await api.request<Load>('/api/backhaul/loads', {
        method: 'POST',
        body: JSON.stringify({
          description: loadForm.description.trim(),
          freightType: loadForm.freightType,
          equipment: loadForm.equipment,
          temperatureC: loadForm.temperatureC.trim() ? Number(loadForm.temperatureC) : null,
          palletCount: Number(loadForm.palletCount),
          dangerousGoods,
          dangerousGoodsClass: dangerousGoods ? loadForm.dangerousGoodsClass.trim() : null,
          origin: loadForm.origin.trim(),
          destination: loadForm.destination.trim(),
          weightKg: Number(loadForm.weightKg),
          heightCm: Number(loadForm.heightCm),
          widthCm: Number(loadForm.widthCm),
          lengthCm: Number(loadForm.lengthCm),
          pickupAt: dates.pickupAt.toISOString(),
          pickupWindowEnd: dates.pickupWindowEnd.toISOString(),
          deliveryWindowStart: dates.deliveryWindowStart.toISOString(),
          deliverBy: dates.deliverBy.toISOString(),
          requestedRate: Number(loadForm.requestedRate),
          massAccurate,
          scheduleSafe,
          primaryDutyAcknowledged,
        }),
      });
      setLoadForm(emptyLoadForm);
      setDates(initialDates());
      setDangerousGoods(false);
      setMassAccurate(false);
      setScheduleSafe(false);
      setPrimaryDutyAcknowledged(false);
      showNotice(created.status === 'PENDING_REVIEW'
        ? 'Load posted and sent to dispatch for review.'
        : 'Load saved on hold because required declarations were not confirmed.');
      await loadWorkspace(api, 'CUSTOMER');
      setTab('Freight');
    } catch (error) {
      showNotice(error instanceof Error ? error.message : 'Could not post this load.', true);
    } finally {
      setBusy(false);
    }
  };

  const decideOffer = async (offer: Offer, decision: 'ACCEPT' | 'DECLINE' | 'COUNTER', counterRate?: number) => {
    if (!api) return;
    setBusy(true);
    try {
      const updated = await api.request<Offer>(`/api/backhaul/offers/${encodeURIComponent(offer.id)}/decision`, {
        method: 'POST',
        body: JSON.stringify({ decision, counterRate: decision === 'COUNTER' ? counterRate : null }),
      });
      showNotice(updated.status === 'EXPIRED'
        ? 'Offer expired because the matching conditions changed.'
        : decision === 'COUNTER'
          ? 'Counteroffer sent.'
          : `Offer ${decision === 'ACCEPT' ? 'accepted' : 'declined'}.`);
      await loadWorkspace(api, 'CUSTOMER');
    } catch (error) {
      showNotice(error instanceof Error ? error.message : 'Could not update this offer.', true);
    } finally {
      setBusy(false);
    }
  };

  const reviewLoad = async (load: Load, decision: 'APPROVE' | 'REJECT', reason = '') => {
    if (!api) return;
    if (decision === 'REJECT' && !reason.trim()) {
      showNotice('A rejection reason is required.', true);
      return;
    }
    setBusy(true);
    try {
      await api.request(`/api/backhaul/loads/${encodeURIComponent(load.id)}/review`, {
        method: 'POST',
        body: JSON.stringify({ decision, reason: decision === 'REJECT' ? reason.trim() : null }),
      });
      showNotice(decision === 'APPROVE' ? 'Load approved and added to matching.' : 'Load rejected with a reason for the shipper.');
      await loadWorkspace(api, identity!.role);
    } catch (error) {
      showNotice(error instanceof Error ? error.message : 'Could not review this load.', true);
    } finally {
      setBusy(false);
    }
  };

  const decideCounter = async (offer: Offer, decision: 'ACCEPT' | 'DECLINE') => {
    if (!api) return;
    setBusy(true);
    try {
      const updated = await api.request<Offer>(`/api/backhaul/offers/${encodeURIComponent(offer.id)}/counter-decision`, {
        method: 'POST',
        body: JSON.stringify({ decision }),
      });
      showNotice(updated.status === 'EXPIRED'
        ? 'Counteroffer expired because the matching conditions changed.'
        : `Counteroffer ${decision === 'ACCEPT' ? 'accepted' : 'declined'}.`);
      await loadWorkspace(api, identity!.role);
    } catch (error) {
      showNotice(error instanceof Error ? error.message : 'Could not update this counteroffer.', true);
    } finally {
      setBusy(false);
    }
  };

  const createOffer = async (suggestion: DispatchSuggestion, draft: OfferDraft) => {
    if (!api) return;
    const rate = Number(draft.offeredRate);
    const workHours = Number(draft.plannedWorkHours);
    const elapsedHours = Number(draft.expectedElapsedHours);
    if (!draft.routeAccessReference.trim() || !Number.isFinite(rate) || rate < suggestion.laneMinimumRate
      || !Number.isFinite(workHours) || workHours <= 0
      || !Number.isFinite(elapsedHours) || elapsedHours < workHours) {
      showNotice('Add route-access evidence, an offer at or above the lane floor, and valid work/elapsed hours.', true);
      return;
    }
    const expiresAt = Math.min(Date.now() + 30 * 60 * 1000, Date.parse(suggestion.pickupAt) - 60 * 1000);
    if (expiresAt <= Date.now()) {
      showNotice('This load is too close to pickup for a valid offer expiry.', true);
      return;
    }
    setBusy(true);
    try {
      const result = await api.request<{ result: string; reasons: string[] }>('/api/backhaul/offers', {
        method: 'POST',
        body: JSON.stringify({
          loadId: suggestion.loadId,
          emptyLegId: suggestion.emptyLegId,
          offeredRate: rate,
          plannedWorkHours: workHours,
          expectedElapsedHours: elapsedHours,
          routeAccessReference: draft.routeAccessReference.trim(),
          expiresAt: new Date(expiresAt).toISOString(),
        }),
      });
      if (result.result !== 'CHECKS_PASSED') {
        showNotice(`Offer blocked: ${result.reasons.join(' ')}`, true);
      } else {
        showNotice('Offer created. Route-access evidence is recorded but not independently verified.');
      }
      await loadWorkspace(api, identity!.role);
    } catch (error) {
      showNotice(error instanceof Error ? error.message : 'Could not create this offer.', true);
    } finally {
      setBusy(false);
    }
  };

  const recordAvailability = async () => {
    if (!api || !work24 || !work7 || !restHours || !diaryReference.trim() || !fitToDrive) {
      showNotice('Complete each field and confirm you are currently fit to drive.', true);
      return;
    }
    if (![work24, work7, restHours].every((value) => Number.isFinite(Number(value)))
      || Number(work24) > 12 || Number(work24) < 0 || Number(work7) > 72 || Number(work7) < 0
      || Number(restHours) > 12 || Number(restHours) < 0) {
      showNotice('Enter hours within the permitted limits: 0–12 hours until rest/24h and 0–72 hours/7d.', true);
      return;
    }
    setBusy(true);
    try {
      await api.request('/api/backhaul/fatigue', {
        method: 'POST',
        body: JSON.stringify({
          hoursOption: 'STANDARD',
          availableWorkHours24h: Number(work24),
          availableWorkHours7d: Number(work7),
          hoursUntilRest: Number(restHours),
          fitToDrive,
          workDiaryReference: diaryReference.trim(),
        }),
      });
      showNotice('Availability recorded. Dispatch can use it for matching for up to one hour.');
    } catch (error) {
      showNotice(error instanceof Error ? error.message : 'Could not record availability.', true);
    } finally {
      setBusy(false);
    }
  };

  const setLoadField = (key: keyof typeof emptyLoadForm, value: string) => {
    setLoadForm((current) => ({ ...current, [key]: value }));
  };

  const openDatePicker = (key: keyof ReturnType<typeof initialDates>) => {
    setPickerDate(dates[key]);
    setPicker(key);
  };

  const confirmDatePicker = () => {
    if (picker) setDates((current) => ({ ...current, [picker]: pickerDate }));
    setPicker(null);
  };

  const tabs = identity?.role === 'CUSTOMER'
    ? ['Freight', 'Post a load']
    : identity?.role === 'COURIER'
      ? ['Availability']
      : ['Review', 'Dispatch'];

  if (loading) {
    return (
      <SafeAreaView style={styles.loadingScreen}>
        <StatusBar style="light" />
        <ActivityIndicator color={colors.teal} size="large" />
        <Text style={styles.loadingText}>Opening Backhaulin…</Text>
      </SafeAreaView>
    );
  }

  if (!identity || !api) {
    return (
      <SafeAreaView style={styles.authScreen}>
        <StatusBar style="light" />
        <ScrollView contentContainerStyle={styles.authContent} keyboardShouldPersistTaps="handled">
          <View style={styles.brandLockup}>
            <View style={styles.brandMark}><Text style={styles.brandMarkText}>B</Text></View>
            <View>
              <Text style={styles.brandName}>backhaulin</Text>
              <Text style={styles.brandSub}>BACKHAUL MARKETPLACE</Text>
            </View>
          </View>
          <Text style={styles.authTitle}>{registerMode ? 'Create your account' : 'Welcome back'}</Text>
          <Text style={styles.authIntro}>
            {registerMode
              ? 'Set up a shipper account to post return freight and manage offers.'
              : 'Sign in to coordinate safer, smarter return freight.'}
          </Text>
          <View style={styles.authCard}>
            <Field label="Server address" value={server} onChangeText={setServer} placeholder="https://backhaulin.example.com" keyboardType="url" autoCapitalize="none" />
            {registerMode ? (
              <Field label="Your name" value={registerName} onChangeText={setRegisterName} placeholder="Full name" />
            ) : null}
            <Field label={registerMode ? 'Email address' : 'Username or email'} value={username} onChangeText={setUsername} placeholder="you@example.com" keyboardType="email-address" autoCapitalize="none" />
            <Field label="Password" value={password} onChangeText={setPassword} placeholder="Enter your password" secureTextEntry autoCapitalize="none" />
            {notice ? <Text accessibilityRole="alert" style={[styles.notice, noticeError && styles.errorNotice]}>{notice}</Text> : null}
            <ActionButton
              label={busy ? 'Please wait…' : registerMode ? 'Create shipper account' : 'Sign in'}
              onPress={() => void signIn(registerMode)}
              disabled={busy}
            />
            <Pressable onPress={() => { setRegisterMode(!registerMode); showNotice(''); }} style={styles.authSwitch}>
              <Text style={styles.authSwitchText}>
                {registerMode ? 'Already have a shipper account? Sign in' : 'New to Backhaulin? Create a shipper account'}
              </Text>
            </Pressable>
          </View>
          <Text style={styles.authFootnote}>Driver, dispatcher, and administrator accounts are set up by Backhaulin staff.</Text>
          <Text style={styles.authFootnote}>Use HTTPS for remote servers. Local testing requires a server address reachable from the phone; the supplied Docker Compose setup binds to localhost only.</Text>
        </ScrollView>
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.screen}>
      <StatusBar style="light" />
      <View style={styles.topbar}>
        <View style={styles.brandLockup}>
          <View style={styles.brandMark}><Text style={styles.brandMarkText}>B</Text></View>
          <View>
            <Text style={styles.topBrandName}>backhaulin</Text>
            <Text style={styles.topBrandSub}>{roleTitle?.toUpperCase()}</Text>
          </View>
        </View>
        <Pressable accessibilityRole="button" onPress={() => void signOut()} style={styles.signOut}>
          <Text style={styles.signOutText}>Sign out</Text>
        </Pressable>
      </View>
      <ScrollView contentContainerStyle={styles.workspace} keyboardShouldPersistTaps="handled">
        <View style={styles.welcomeRow}>
          <View style={{ flex: 1 }}>
            <Text style={styles.eyebrow}>YOUR WORKSPACE</Text>
            <Text style={styles.welcomeTitle}>Hi, {accountName.split(' ')[0] || 'there'}.</Text>
          </View>
          <Pressable accessibilityRole="button" onPress={() => void refresh()} style={styles.refreshButton}>
            <Text style={styles.refreshText}>{busy ? '…' : 'Refresh'}</Text>
          </Pressable>
        </View>
        <Text style={styles.welcomeCopy}>
          {identity.role === 'CUSTOMER'
            ? 'Manage your freight and dispatch offers.'
            : identity.role === 'COURIER'
              ? 'Record your work-diary availability for dispatch.'
              : 'Review freight and monitor the backhaul network.'}
        </Text>
        {notice ? <Text accessibilityLiveRegion={noticeError ? 'assertive' : 'polite'} style={[styles.notice, noticeError && styles.errorNotice]}>{notice}</Text> : null}

        {tabs.length > 1 ? (
          <View style={styles.tabBar}>
            {tabs.map((item) => (
              <Pressable key={item} onPress={() => setTab(item)} style={[styles.tab, tab === item && styles.tabActive]}>
                <Text style={[styles.tabText, tab === item && styles.tabTextActive]}>{item}</Text>
              </Pressable>
            ))}
          </View>
        ) : null}

        {identity.role === 'CUSTOMER' && tab === 'Freight' ? (
          <>
            <SectionTitle title="Your loads" count={loads.length} />
            {loads.length ? loads.map((load) => (
              <Card key={load.id}>
                <View style={styles.cardHeading}>
                  <Text style={styles.routeText}>{load.origin}  →  {load.destination}</Text>
                  <Text style={styles.status}>{load.status?.replaceAll('_', ' ')}</Text>
                </View>
                <Text style={styles.bodyText}>{load.description}</Text>
                <Text style={styles.metaText}>{load.freightType} · {load.equipment} · {load.requestedRate ? `$${load.requestedRate} AUD requested` : ''}</Text>
                {load.pickupAt ? <Text style={styles.metaText}>Pickup {displayDate(load.pickupAt)}</Text> : null}
                {load.deliverBy ? <Text style={styles.metaText}>Deliver by {displayDate(load.deliverBy)}</Text> : null}
                {load.rejectionReason ? <Text style={styles.rejectionReason}>Review: {load.rejectionReason}</Text> : null}
              </Card>
            )) : <EmptyState text="No freight posted yet. Create a load to get started." />}

            <SectionTitle title="Dispatch offers" count={offers.length} />
            {offers.length ? offers.map((offer) => (
              <OfferCard key={offer.id} offer={offer} busy={busy} onDecision={decideOffer} />
            )) : <EmptyState text="You don’t have any offers yet." />}
          </>
        ) : null}

        {identity.role === 'CUSTOMER' && tab === 'Post a load' ? (
          <>
            <Card>
              <Text style={styles.formTitle}>Post return freight</Text>
              <Text style={styles.formIntro}>Provide accurate freight, timing and rate details. Your submission goes to dispatch for review.</Text>
              <Field label="Freight description" value={loadForm.description} onChangeText={(value) => setLoadField('description', value)} placeholder="Goods, packaging and handling needs" multiline />
              <Field label="Freight type" value={loadForm.freightType} onChangeText={(value) => setLoadField('freightType', value)} placeholder="e.g. General palletised" />
              <Field label="Equipment required" value={loadForm.equipment} onChangeText={(value) => setLoadField('equipment', value)} placeholder="e.g. Curtainsider / tautliner" />
              <Field label="Temperature requirement (°C, if applicable)" value={loadForm.temperatureC} onChangeText={(value) => setLoadField('temperatureC', value)} keyboardType="decimal-pad" placeholder="For refrigerated freight" />
              <View style={styles.twoFields}>
                <View style={styles.halfField}><Field label="Pallet / unit count" value={loadForm.palletCount} onChangeText={(value) => setLoadField('palletCount', value)} keyboardType="numeric" /></View>
                <View style={styles.halfField}><Field label="Gross mass (kg)" value={loadForm.weightKg} onChangeText={(value) => setLoadField('weightKg', value)} keyboardType="decimal-pad" /></View>
              </View>
              <View style={styles.twoFields}>
                <View style={styles.halfField}><Field label="Height (cm)" value={loadForm.heightCm} onChangeText={(value) => setLoadField('heightCm', value)} keyboardType="decimal-pad" /></View>
                <View style={styles.halfField}><Field label="Width (cm)" value={loadForm.widthCm} onChangeText={(value) => setLoadField('widthCm', value)} keyboardType="decimal-pad" /></View>
              </View>
              <Field label="Length (cm)" value={loadForm.lengthCm} onChangeText={(value) => setLoadField('lengthCm', value)} keyboardType="decimal-pad" />
              <Field label="Pickup location" value={loadForm.origin} onChangeText={(value) => setLoadField('origin', value)} placeholder="Suburb, postcode or address" />
              <Field label="Delivery location" value={loadForm.destination} onChangeText={(value) => setLoadField('destination', value)} placeholder="Suburb, postcode or address" />
              <Text style={styles.fieldLabel}>Pickup and delivery windows</Text>
              {([
                ['pickupAt', 'Pickup opens'],
                ['pickupWindowEnd', 'Pickup closes'],
                ['deliveryWindowStart', 'Delivery opens'],
                ['deliverBy', 'Deliver by'],
              ] as const).map(([key, label]) => (
                <Pressable key={key} accessibilityRole="button" onPress={() => openDatePicker(key)} style={styles.dateButton}>
                  <Text style={styles.dateLabel}>{label}</Text>
                  <Text style={styles.dateValue}>{dates[key].toLocaleString()}</Text>
                </Pressable>
              ))}
              <Field label="Requested rate (AUD)" value={loadForm.requestedRate} onChangeText={(value) => setLoadField('requestedRate', value)} keyboardType="decimal-pad" />
              <CheckRow label="This freight contains dangerous goods." value={dangerousGoods} onChange={setDangerousGoods} />
              {dangerousGoods ? <Field label="Dangerous-goods class / UN number" value={loadForm.dangerousGoodsClass} onChangeText={(value) => setLoadField('dangerousGoodsClass', value)} placeholder="e.g. Class 3, UN 1203" /> : null}
              <View style={styles.declarationBox}>
                <Text style={styles.declarationTitle}>Chain of Responsibility declarations</Text>
                <CheckRow label="I confirm the declared freight mass is accurate." value={massAccurate} onChange={setMassAccurate} />
                <CheckRow label="I have considered safe pickup, delivery and schedule arrangements." value={scheduleSafe} onChange={setScheduleSafe} />
                <CheckRow label="I acknowledge my applicable duties; this does not transfer or discharge them." value={primaryDutyAcknowledged} onChange={setPrimaryDutyAcknowledged} />
              </View>
              <ActionButton label={busy ? 'Posting…' : 'Post load for review'} onPress={() => void postLoad()} disabled={busy} />
            </Card>
            <Text style={styles.safetyNote}>Backhaulin is operational decision support, not certification of legal compliance, fatigue status or route access. Independently validate the route and operating plan.</Text>
          </>
        ) : null}

        {identity.role === 'COURIER' ? (
          <>
            <Card>
              <Text style={styles.formTitle}>Work-diary availability</Text>
              <Text style={styles.formIntro}>Availability is self-reported and may be used for matching for up to one hour.</Text>
              <View style={styles.twoFields}>
                <View style={styles.halfField}><Field label="Work hours available in next 24h" value={work24} onChangeText={setWork24} keyboardType="decimal-pad" placeholder="0–12" /></View>
                <View style={styles.halfField}><Field label="Work hours available in next 7d" value={work7} onChangeText={setWork7} keyboardType="decimal-pad" placeholder="0–72" /></View>
              </View>
              <Field label="Hours until required rest" value={restHours} onChangeText={setRestHours} keyboardType="decimal-pad" placeholder="0–12" />
              <Field label="Work diary / EWD reference" value={diaryReference} onChangeText={setDiaryReference} placeholder="Enter your work-diary reference" />
              <CheckRow label="I confirm I am currently fit to drive. This does not replace the duty not to drive while fatigued." value={fitToDrive} onChange={setFitToDrive} />
              <ActionButton label={busy ? 'Recording…' : 'Record availability'} onPress={() => void recordAvailability()} disabled={busy} />
            </Card>
            <Text style={styles.safetyNote}>This check does not calculate all rolling work/rest windows or mandatory breaks and is not a substitute for your approved work diary or applicable fatigue requirements.</Text>
          </>
        ) : null}

        {(identity.role === 'ADMIN' || identity.role === 'DISPATCHER') && tab === 'Review' ? (
          <>
            <SectionTitle title="Loads awaiting review" count={reviewLoads.length} />
            {reviewLoads.length ? reviewLoads.map((load) => (
              <ReviewCard key={load.id} load={load} busy={busy} onDecision={reviewLoad} />
            )) : <EmptyState text="No loads are waiting for review." />}
            <Text style={styles.safetyNote}>Review shipper declarations and validate route access and the operating plan independently before dispatch.</Text>
          </>
        ) : null}

        {(identity.role === 'ADMIN' || identity.role === 'DISPATCHER') && tab === 'Dispatch' ? (
          <>
            <SectionTitle title="Suggested matches" count={suggestions.length} />
            {suggestions.length ? suggestions.map((suggestion) => (
              <SuggestionCard
                key={`${suggestion.loadId}-${suggestion.emptyLegId}`}
                suggestion={suggestion}
                busy={busy}
                onCreate={createOffer}
              />
            )) : <EmptyState text="No eligible load and empty-leg matches are available right now." />}
            <SectionTitle title="Open loads" count={openLoads.length} />
            {openLoads.length ? openLoads.map((load) => (
              <Card key={load.id}>
                <Text style={styles.routeText}>{load.origin}  →  {load.destination}</Text>
                <Text style={styles.bodyText}>{load.description}</Text>
                <Text style={styles.metaText}>{load.freightType} · {load.equipment} · {load.weightKg} kg</Text>
                <Text style={styles.metaText}>Requested rate ${load.requestedRate} AUD</Text>
              </Card>
            )) : <EmptyState text="No approved open loads are available." />}
            <SectionTitle title="Offers and counteroffers" count={activeOffers.length} />
            {activeOffers.length ? activeOffers.map((offer) => (
              <Card key={offer.id}>
                <View style={styles.cardHeading}>
                  <Text style={styles.offerPrice}>${offer.offeredRate} AUD</Text>
                  <Text style={styles.status}>{offer.status}</Text>
                </View>
                <Text style={styles.metaText}>Offer expires {displayDate(offer.expiresAt)}</Text>
                {offer.counterRate !== undefined && offer.counterRate !== null
                  ? <Text style={styles.metaText}>Shipper counter ${offer.counterRate} AUD</Text>
                  : null}
                {offer.status === 'COUNTERED' ? (
                  <View style={styles.actions}>
                    <ActionButton label="Accept counter" onPress={() => void decideCounter(offer, 'ACCEPT')} disabled={busy} />
                    <ActionButton label="Decline" onPress={() => void decideCounter(offer, 'DECLINE')} quiet disabled={busy} />
                  </View>
                ) : null}
              </Card>
            )) : <EmptyState text="No active offers." />}
            <Text style={styles.safetyNote}>Offers are not route, access or fatigue certification. Confirm all operating constraints before dispatch.</Text>
          </>
        ) : null}

        <Text style={styles.serverFoot}>{server}</Text>
      </ScrollView>

      <Modal animationType="fade" transparent visible={picker !== null} onRequestClose={() => setPicker(null)}>
        <View style={styles.modalScrim}>
          <View style={styles.dateModal}>
            <Text style={styles.formTitle}>Choose date and time</Text>
            <DateTimePicker
              display={Platform.OS === 'ios' ? 'spinner' : 'default'}
              mode="datetime"
              onChange={(_, selected) => { if (selected) setPickerDate(selected); }}
              value={pickerDate}
            />
            <View style={styles.actions}>
              <ActionButton label="Cancel" onPress={() => setPicker(null)} quiet />
              <ActionButton label="Done" onPress={confirmDatePicker} />
            </View>
          </View>
        </View>
      </Modal>
    </SafeAreaView>
  );
}

function EmptyState({ text }: { text: string }) {
  return (
    <View style={styles.emptyState}>
      <Text style={styles.emptyText}>{text}</Text>
    </View>
  );
}

function OfferCard({
  offer,
  busy,
  onDecision,
}: {
  offer: Offer;
  busy: boolean;
  onDecision: (offer: Offer, decision: 'ACCEPT' | 'DECLINE' | 'COUNTER', counterRate?: number) => void;
}) {
  const [counter, setCounter] = useState('');
  return (
    <Card>
      <View style={styles.cardHeading}>
        <Text style={styles.offerPrice}>${offer.offeredRate} AUD</Text>
        <Text style={styles.status}>{offer.status}</Text>
      </View>
      <Text style={styles.metaText}>Expires {displayDate(offer.expiresAt)}</Text>
      {offer.status === 'OFFERED' ? (
        <>
          <View style={styles.actions}>
            <ActionButton label="Accept" onPress={() => onDecision(offer, 'ACCEPT')} disabled={busy} />
            <ActionButton label="Decline" onPress={() => onDecision(offer, 'DECLINE')} quiet disabled={busy} />
          </View>
          <View style={styles.counterRow}>
            <View style={styles.counterInput}>
              <Field label="Counter rate (AUD)" value={counter} onChangeText={setCounter} keyboardType="decimal-pad" placeholder="Enter amount" />
            </View>
            <ActionButton label="Counter" onPress={() => {
              const amount = Number(counter);
              if (!counter || !Number.isFinite(amount) || amount < 0) {
                Alert.alert('Check counter rate', 'Enter a valid non-negative counter rate.');
                return;
              }
              onDecision(offer, 'COUNTER', amount);
            }} disabled={busy} />
          </View>
        </>
      ) : offer.counterRate !== undefined && offer.counterRate !== null ? (
        <Text style={styles.metaText}>Your counter: ${offer.counterRate} AUD</Text>
      ) : null}
    </Card>
  );
}

function ReviewCard({
  load,
  busy,
  onDecision,
}: {
  load: Load;
  busy: boolean;
  onDecision: (load: Load, decision: 'APPROVE' | 'REJECT', reason?: string) => void;
}) {
  const [rejecting, setRejecting] = useState(false);
  const [reason, setReason] = useState('');
  return (
    <Card>
      <Text style={styles.routeText}>{load.origin}  →  {load.destination}</Text>
      <Text style={styles.bodyText}>{load.description}</Text>
      <Text style={styles.metaText}>{load.freightType} · {load.equipment} · {load.requestedRate ? `$${load.requestedRate} AUD` : ''}</Text>
      {load.pickupAt ? <Text style={styles.metaText}>Pickup {displayDate(load.pickupAt)}</Text> : null}
      {load.deliverBy ? <Text style={styles.metaText}>Deliver by {displayDate(load.deliverBy)}</Text> : null}
      {rejecting ? (
        <>
          <Field label="Reason for rejection" value={reason} onChangeText={setReason} placeholder="Give the shipper a clear reason" multiline />
          <View style={styles.actions}>
            <ActionButton label="Confirm rejection" onPress={() => {
              onDecision(load, 'REJECT', reason);
              setRejecting(false);
              setReason('');
            }} disabled={busy} />
            <ActionButton label="Cancel" onPress={() => setRejecting(false)} quiet />
          </View>
        </>
      ) : (
        <View style={styles.actions}>
          <ActionButton label="Approve" onPress={() => onDecision(load, 'APPROVE')} disabled={busy} />
          <ActionButton label="Reject" onPress={() => setRejecting(true)} quiet disabled={busy} />
        </View>
      )}
    </Card>
  );
}

function SuggestionCard({
  suggestion,
  busy,
  onCreate,
}: {
  suggestion: DispatchSuggestion;
  busy: boolean;
  onCreate: (suggestion: DispatchSuggestion, draft: OfferDraft) => void;
}) {
  const [draft, setDraft] = useState<OfferDraft>({
    offeredRate: String(suggestion.suggestedRate),
    plannedWorkHours: '',
    expectedElapsedHours: '',
    routeAccessReference: '',
  });
  const update = (key: keyof OfferDraft, value: string) => setDraft((current) => ({ ...current, [key]: value }));
  return (
    <Card>
      <View style={styles.cardHeading}>
        <Text style={styles.routeText}>{suggestion.origin}  →  {suggestion.destination}</Text>
        <Text style={styles.status}>Score {suggestion.score}</Text>
      </View>
      <Text style={styles.metaText}>
        Driver {suggestion.courierId} · suggested ${suggestion.suggestedRate} AUD · lane floor ${suggestion.laneMinimumRate} AUD
      </Text>
      <Text style={styles.metaText}>Pickup {displayDate(suggestion.pickupAt)} · leg available {displayDate(suggestion.availableAt)}</Text>
      <Field label="Offer rate (AUD)" value={draft.offeredRate} onChangeText={(value) => update('offeredRate', value)} keyboardType="decimal-pad" />
      <View style={styles.twoFields}>
        <View style={styles.halfField}><Field label="Planned work hours" value={draft.plannedWorkHours} onChangeText={(value) => update('plannedWorkHours', value)} keyboardType="decimal-pad" /></View>
        <View style={styles.halfField}><Field label="Expected elapsed hours" value={draft.expectedElapsedHours} onChangeText={(value) => update('expectedElapsedHours', value)} keyboardType="decimal-pad" /></View>
      </View>
      <Field label="Route-access evidence reference" value={draft.routeAccessReference} onChangeText={(value) => update('routeAccessReference', value)} placeholder="NHVR Journey Planner / permit reference" />
      <Text style={styles.metaText}>Offer expiry is set to the earlier of 30 minutes from now or one minute before pickup.</Text>
      <ActionButton label={busy ? 'Creating…' : 'Create offer'} onPress={() => onCreate(suggestion, draft)} disabled={busy} />
    </Card>
  );
}

const styles = StyleSheet.create({
  loadingScreen: { flex: 1, backgroundColor: colors.canvas, alignItems: 'center', justifyContent: 'center', gap: 12 },
  loadingText: { color: colors.muted, fontSize: 15 },
  authScreen: { flex: 1, backgroundColor: colors.navy },
  authContent: { flexGrow: 1, justifyContent: 'center', padding: 24, paddingTop: 64, paddingBottom: 36 },
  brandLockup: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  brandMark: { width: 42, height: 42, borderRadius: 13, backgroundColor: colors.teal, alignItems: 'center', justifyContent: 'center' },
  brandMarkText: { color: colors.white, fontSize: 23, fontWeight: '800' },
  brandName: { color: colors.white, fontSize: 22, fontWeight: '800', letterSpacing: -0.5 },
  brandSub: { color: '#b2c7d4', fontSize: 9, fontWeight: '700', letterSpacing: 1.8, marginTop: 2 },
  authTitle: { color: colors.white, fontSize: 34, fontWeight: '800', letterSpacing: -0.7, marginTop: 48 },
  authIntro: { color: '#bdccd7', fontSize: 16, lineHeight: 23, marginTop: 9, marginBottom: 26 },
  authCard: { backgroundColor: colors.white, borderRadius: 20, padding: 20 },
  field: { marginBottom: 15 },
  fieldLabel: { color: colors.ink, fontSize: 13, fontWeight: '700', marginBottom: 7 },
  input: { borderWidth: 1, borderColor: colors.line, borderRadius: 11, backgroundColor: colors.white, color: colors.ink, fontSize: 15, minHeight: 48, paddingHorizontal: 13, paddingVertical: 11 },
  multilineInput: { minHeight: 82, textAlignVertical: 'top' },
  button: { minHeight: 46, borderRadius: 11, backgroundColor: colors.teal, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 16, paddingVertical: 11 },
  buttonText: { color: colors.white, fontSize: 14, fontWeight: '800' },
  quietButton: { backgroundColor: colors.pale },
  quietButtonText: { color: colors.tealDark },
  disabledButton: { opacity: 0.55 },
  authSwitch: { paddingVertical: 16, alignItems: 'center' },
  authSwitchText: { color: colors.tealDark, fontSize: 13, fontWeight: '700', textAlign: 'center' },
  authFootnote: { color: '#aebfca', fontSize: 12, lineHeight: 18, marginTop: 17 },
  notice: { color: colors.tealDark, backgroundColor: colors.pale, borderRadius: 10, padding: 12, fontSize: 13, lineHeight: 19, marginVertical: 10 },
  errorNotice: { color: colors.red, backgroundColor: colors.paleRed },
  screen: { flex: 1, backgroundColor: colors.canvas },
  topbar: { minHeight: 74, backgroundColor: colors.navy, paddingHorizontal: 20, paddingVertical: 13, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  topBrandName: { color: colors.white, fontSize: 18, fontWeight: '800' },
  topBrandSub: { color: '#b2c7d4', fontSize: 9, fontWeight: '700', letterSpacing: 1.4, marginTop: 2 },
  signOut: { paddingHorizontal: 12, paddingVertical: 9, borderWidth: 1, borderColor: '#547083', borderRadius: 10 },
  signOutText: { color: colors.white, fontSize: 12, fontWeight: '700' },
  workspace: { padding: 18, paddingBottom: 42 },
  welcomeRow: { flexDirection: 'row', alignItems: 'center', marginTop: 10 },
  eyebrow: { color: colors.teal, fontSize: 10, fontWeight: '800', letterSpacing: 1.5 },
  welcomeTitle: { color: colors.ink, fontSize: 28, fontWeight: '800', letterSpacing: -0.5, marginTop: 5 },
  welcomeCopy: { color: colors.muted, fontSize: 14, lineHeight: 20, marginTop: 6, marginBottom: 14 },
  refreshButton: { borderRadius: 10, backgroundColor: colors.white, borderWidth: 1, borderColor: colors.line, paddingHorizontal: 14, paddingVertical: 10 },
  refreshText: { color: colors.tealDark, fontSize: 13, fontWeight: '700' },
  tabBar: { flexDirection: 'row', backgroundColor: '#e7edef', borderRadius: 12, padding: 4, marginTop: 4, marginBottom: 22 },
  tab: { flex: 1, minHeight: 39, borderRadius: 9, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 6 },
  tabActive: { backgroundColor: colors.white, shadowColor: '#263b4b', shadowOpacity: 0.08, shadowRadius: 5, shadowOffset: { width: 0, height: 2 }, elevation: 1 },
  tabText: { color: colors.muted, fontSize: 13, fontWeight: '700' },
  tabTextActive: { color: colors.ink },
  sectionTitleRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginTop: 13, marginBottom: 10 },
  sectionTitle: { color: colors.ink, fontSize: 17, fontWeight: '800' },
  count: { color: colors.tealDark, backgroundColor: colors.pale, borderRadius: 20, paddingHorizontal: 10, paddingVertical: 4, fontSize: 12, fontWeight: '800' },
  card: { backgroundColor: colors.white, borderColor: colors.line, borderWidth: 1, borderRadius: 15, padding: 15, marginBottom: 12 },
  cardHeading: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: 8, marginBottom: 7 },
  routeText: { color: colors.ink, flex: 1, fontSize: 16, fontWeight: '800', lineHeight: 22 },
  status: { color: colors.tealDark, backgroundColor: colors.pale, borderRadius: 20, overflow: 'hidden', paddingHorizontal: 8, paddingVertical: 5, fontSize: 10, fontWeight: '800' },
  bodyText: { color: colors.ink, fontSize: 14, lineHeight: 20, marginTop: 4 },
  metaText: { color: colors.muted, fontSize: 12, lineHeight: 18, marginTop: 6 },
  rejectionReason: { color: colors.red, fontSize: 13, lineHeight: 18, marginTop: 8 },
  offerPrice: { color: colors.ink, fontSize: 18, fontWeight: '800' },
  actions: { flexDirection: 'row', gap: 9, marginTop: 14 },
  emptyState: { borderStyle: 'dashed', borderWidth: 1, borderColor: '#cbd8dc', borderRadius: 14, backgroundColor: '#f8fafb', padding: 19, marginBottom: 15 },
  emptyText: { color: colors.muted, fontSize: 13, lineHeight: 20, textAlign: 'center' },
  formTitle: { color: colors.ink, fontSize: 20, fontWeight: '800', marginBottom: 6 },
  formIntro: { color: colors.muted, fontSize: 13, lineHeight: 19, marginBottom: 17 },
  twoFields: { flexDirection: 'row', gap: 10 },
  halfField: { flex: 1 },
  checkRow: { flexDirection: 'row', alignItems: 'flex-start', gap: 10, paddingVertical: 9 },
  checkbox: { width: 21, height: 21, borderRadius: 6, borderWidth: 1.5, borderColor: '#9eafb8', backgroundColor: colors.white, alignItems: 'center', justifyContent: 'center', marginTop: 1 },
  checkboxChecked: { backgroundColor: colors.teal, borderColor: colors.teal },
  checkmark: { color: colors.white, fontSize: 14, fontWeight: '900', lineHeight: 17 },
  checkText: { flex: 1, color: colors.ink, fontSize: 13, lineHeight: 19 },
  declarationBox: { backgroundColor: '#f5f8f8', borderWidth: 1, borderColor: colors.line, borderRadius: 12, padding: 12, marginBottom: 17 },
  declarationTitle: { color: colors.ink, fontSize: 14, fontWeight: '800', marginBottom: 5 },
  dateButton: { borderWidth: 1, borderColor: colors.line, borderRadius: 11, paddingHorizontal: 13, paddingVertical: 10, marginTop: 8, marginBottom: 5 },
  dateLabel: { color: colors.muted, fontSize: 11, fontWeight: '700' },
  dateValue: { color: colors.ink, fontSize: 13, fontWeight: '700', marginTop: 4 },
  safetyNote: { color: colors.muted, fontSize: 11, lineHeight: 17, marginTop: 2, marginBottom: 18 },
  serverFoot: { color: '#8797a2', fontSize: 10, textAlign: 'center', marginTop: 20 },
  counterRow: { flexDirection: 'row', alignItems: 'flex-end', gap: 10, marginTop: 4 },
  counterInput: { flex: 1 },
  modalScrim: { flex: 1, backgroundColor: 'rgba(7, 24, 37, 0.55)', justifyContent: 'center', padding: 18 },
  dateModal: { backgroundColor: colors.white, borderRadius: 18, padding: 18 },
});
