(() => {
  const { byId, api, requireRole, signOut, escapeHtml, setMessage } = PP;
  let identity;
  let loads = [];
  let emptyLegs = [];
  let trucks = [];
  let selectedTruckId = '';
  const deckSlots = Array.from({ length: 22 }, (_, index) => index < 16);

  function renderDeckBuilder() {
    const activeTrucks = trucks.filter(truck => truck.active);
    if (!activeTrucks.some(truck => truck.courierId === selectedTruckId)) {
      selectedTruckId = activeTrucks[0]?.courierId || '';
    }

    byId('deckVehicles').innerHTML = activeTrucks.length
      ? activeTrucks.map(truck => `<button class="deck-vehicle${truck.courierId === selectedTruckId ? ' selected' : ''}"
          type="button" data-deck-truck="${escapeHtml(truck.courierId)}"
          aria-pressed="${truck.courierId === selectedTruckId}">
          <strong>${escapeHtml(truck.equipment)}</strong><span>${escapeHtml(truck.courierId)}</span></button>`).join('')
      : '<p class="field-note">No active truck profiles. Register one in Dispatch and matching tools to continue.</p>';

    byId('deckMap').innerHTML = deckSlots.map((loaded, index) =>
      `<button class="deck-slot${loaded ? ' loaded' : ' open'}" type="button"
        data-deck-slot="${index}" aria-pressed="${!loaded}"
        aria-label="Pallet position ${index + 1}, ${loaded ? 'marked loaded' : 'marked open'}; click to toggle">
        ${loaded ? '<span class="deck-pallet" aria-hidden="true"></span><span class="sr-only">Loaded</span>'
          : '<span aria-hidden="true">+</span><small>OPEN</small>'}</button>`
    ).join('');
    byId('deckOpenCount').textContent = String(deckSlots.filter(loaded => !loaded).length);

    const selectedTruck = activeTrucks.find(truck => truck.courierId === selectedTruckId);
    byId('deckPayload').textContent = selectedTruck
      ? `${Number(selectedTruck.payloadKg).toLocaleString()} kg`
      : 'Choose a truck profile';
    byId('publishDeckButton').disabled = !selectedTruck;
  }

  function freightSummary(load) {
    return [
      load.freightType,
      load.equipment,
      load.palletCount == null ? null : `${load.palletCount} pallets/units`,
      load.temperatureC == null ? null : `${load.temperatureC} C`,
      load.dangerousGoods ? `DG: ${load.dangerousGoodsClass}` : null
    ].filter(Boolean).map(escapeHtml).join(' · ');
  }

  function loadWindows(load) {
    const pickupEnd = load.pickupWindowEnd || load.pickupAt;
    const deliveryStart = load.deliveryWindowStart || load.deliverBy;
    return `Pickup ${new Date(load.pickupAt).toLocaleString()} to ${new Date(pickupEnd).toLocaleString()} · `
      + `Delivery ${new Date(deliveryStart).toLocaleString()} to ${new Date(load.deliverBy).toLocaleString()}`;
  }

  async function loadDriverApplications() {
    const applications = await api('/api/admin/driver-applications');
    byId('driverApplications').innerHTML = applications.length ? applications.map(application =>
      `<div class="support-item">
        <strong>${escapeHtml(application.licenceName)} · ${escapeHtml(application.courierId)}</strong>
        <span>Contact: ${escapeHtml(application.email)}</span>
        <span>Licence: ${escapeHtml(application.licenceNumber)} · ${escapeHtml(application.licenceState)}
        · ${escapeHtml(application.licenceClass)} · expires ${escapeHtml(application.licenceExpiry)}</span>
        <span>Submitted ${escapeHtml(new Date(application.submittedAt).toLocaleString())}</span>
        <button class="button button-primary" type="button" data-driver-decision="APPROVE" data-driver-id="${escapeHtml(application.courierId)}">Approve</button>
        <button class="button button-quiet" type="button" data-driver-decision="REJECT" data-driver-id="${escapeHtml(application.courierId)}">Reject</button>
      </div>`
    ).join('') : '<p class="field-note">No driver applications are awaiting review.</p>';
  }

  async function loadShipperData() {
    const [mine, offers] = await Promise.all([api('/api/backhaul/loads/mine'), api('/api/backhaul/offers/mine')]);
    byId('myLoads').innerHTML = `<h3>Your loads</h3>${mine.length ? mine.map(load =>
      `<div class="support-item"><strong>${escapeHtml(load.origin)} → ${escapeHtml(load.destination)}</strong>
        <span>${escapeHtml(load.description)} · ${escapeHtml(load.status)} · ${freightSummary(load)}</span>
        <span>${escapeHtml(loadWindows(load))}</span>
        ${load.rejectionReason ? `<span>Review reason: ${escapeHtml(load.rejectionReason)}</span>` : ''}</div>`
    ).join('') : '<p class="field-note">No backhaul loads posted yet.</p>'}`;
    byId('myOffers').innerHTML = `<h3>Offers</h3>${offers.length ? offers.map(offer => {
      const actions = offer.status === 'OFFERED'
        ? `<button class="button button-primary" data-decision="ACCEPT" data-id="${escapeHtml(offer.id)}">Accept</button>
           <button class="button button-quiet" data-decision="DECLINE" data-id="${escapeHtml(offer.id)}">Decline</button>
           <input data-counter-rate="${escapeHtml(offer.id)}" type="number" min="0" step="0.01" placeholder="Counter rate">
           <button class="button button-quiet" data-decision="COUNTER" data-id="${escapeHtml(offer.id)}">Counter</button>` : '';
      return `<div class="support-item"><strong>$${escapeHtml(offer.offeredRate)} · ${escapeHtml(offer.status)}</strong>
        <span>Expires ${escapeHtml(new Date(offer.expiresAt).toLocaleString())}</span>${actions}</div>`;
    }).join('') : '<p class="field-note">No active offers.</p>'}`;
    byId('myOffers').querySelectorAll('[data-decision]').forEach(button => button.addEventListener('click', async () => {
      try {
        const updated = await api(`/api/backhaul/offers/${encodeURIComponent(button.dataset.id)}/decision`, {
          method: 'POST', body: JSON.stringify({
            decision: button.dataset.decision,
            counterRate: button.dataset.decision === 'COUNTER'
              ? Number(byId('myOffers').querySelector(`[data-counter-rate="${CSS.escape(button.dataset.id)}"]`).value)
              : null
          })
        });
        setMessage('loadMessage', updated.status === 'EXPIRED'
          ? 'Offer expired because the matching conditions changed.' : 'Offer decision recorded.',
          updated.status === 'EXPIRED' ? 'error' : 'success');
        await loadShipperData();
      } catch (error) {
        setMessage('loadMessage', `Could not update offer: ${error.message}`, 'error');
      }
    }));
  }

  async function loadDispatchData() {
    const [pendingLoads, openLoads, legs, floors, activeOffers, truckProfiles] = await Promise.all([
      api('/api/backhaul/loads/review'), api('/api/backhaul/loads'), api('/api/backhaul/empty-legs'),
      api('/api/backhaul/rate-floors'), api('/api/backhaul/offers'), api('/api/backhaul/trucks')
    ]);
    loads = openLoads;
    emptyLegs = legs;
    trucks = truckProfiles;
    renderDeckBuilder();
    byId('pendingReviews').innerHTML = pendingLoads.length ? pendingLoads.map(load =>
      `<div class="support-item"><strong>${escapeHtml(load.origin)} → ${escapeHtml(load.destination)}</strong>
        <span>${escapeHtml(load.description)} · ${freightSummary(load)}</span>
        <span>${escapeHtml(loadWindows(load))}</span>
        <button class="button button-primary" data-review-decision="APPROVE" data-review-load="${escapeHtml(load.id)}">Approve</button>
        <button class="button button-quiet" data-review-decision="REJECT" data-review-load="${escapeHtml(load.id)}">Reject</button></div>`
    ).join('') : '<p class="field-note">No loads are awaiting review.</p>';
    byId('pendingReviews').querySelectorAll('[data-review-decision]').forEach(button => button.addEventListener('click', async () => {
      const decision = button.dataset.reviewDecision;
      let reason = null;
      if (decision === 'REJECT') {
        reason = window.prompt('Enter a reason for rejecting this load:');
        if (reason === null) return;
        if (!reason.trim()) {
          setMessage('reviewMessage', 'A rejection reason is required.', 'error');
          return;
        }
      }
      try {
        await api(`/api/backhaul/loads/${encodeURIComponent(button.dataset.reviewLoad)}/review`, {
          method: 'POST', body: JSON.stringify({ decision, reason })
        });
        setMessage('reviewMessage', decision === 'APPROVE'
          ? 'Load approved and added to matching.' : 'Load rejected; the shipper can see the reason.', 'success');
        await loadDispatchData();
      } catch (error) {
        setMessage('reviewMessage', `Could not review load: ${error.message}`, 'error');
      }
    }));
    byId('offerLoad').innerHTML = loads.map(load =>
      `<option value="${escapeHtml(load.id)}">${escapeHtml(load.origin)} → ${escapeHtml(load.destination)} · ${escapeHtml(load.description)}</option>`
    ).join('');
    byId('offerEmptyLeg').innerHTML = emptyLegs.map(leg =>
      `<option value="${escapeHtml(leg.id)}">${escapeHtml(leg.courierId)} · ${escapeHtml(leg.origin)} → ${escapeHtml(leg.destination)}</option>`
    ).join('');
    byId('offerForm').querySelector('button[type="submit"]').disabled = !loads.length || !emptyLegs.length;
    byId('matchingLoads').innerHTML = loads.length ? loads.map(load =>
      `<div class="support-item"><strong>${escapeHtml(load.origin)} → ${escapeHtml(load.destination)}</strong>
        <span>${escapeHtml(load.description)} · ${freightSummary(load)} · ${escapeHtml(load.weightKg)} kg · $${escapeHtml(load.requestedRate)}</span>
        <span>${escapeHtml(loadWindows(load))}</span>
        <button class="button button-quiet" data-load-checks="${escapeHtml(load.id)}">Check history</button></div>`
    ).join('') : '<p class="field-note">No open backhaul loads.</p>';
    byId('rateFloorList').innerHTML = floors.length ? floors.map(floor =>
      `<div class="support-item"><strong>${escapeHtml(floor.origin)} → ${escapeHtml(floor.destination)}</strong>
        <span>Minimum rate $${escapeHtml(floor.minimumRate)} · updated ${escapeHtml(new Date(floor.updatedAt).toLocaleString())}</span>
        <button class="button button-quiet" data-rate-origin="${escapeHtml(floor.origin)}"
          data-rate-destination="${escapeHtml(floor.destination)}">Rate history</button></div>`
    ).join('') : '<p class="field-note">Configure a lane floor before creating offers.</p>';
    byId('rateFloorList').querySelectorAll('[data-rate-origin]').forEach(button => button.addEventListener('click', async () => {
      try {
        const query = new URLSearchParams({ origin: button.dataset.rateOrigin, destination: button.dataset.rateDestination });
        const history = await api(`/api/backhaul/rate-floors/history?${query}`);
        byId('rateHistoryDetails').innerHTML = history.map(item =>
          `<div class="support-item"><strong>$${escapeHtml(item.newRate)}</strong><span>Previous: $${escapeHtml(item.previousRate)}
          · ${escapeHtml(item.changedBy)} · ${escapeHtml(new Date(item.changedAt).toLocaleString())}</span></div>`
        ).join('') || '<p class="field-note">No rate changes recorded.</p>';
      } catch (error) {
        byId('rateHistoryDetails').textContent = `Could not load rate history: ${error.message}`;
      }
    }));
    byId('matchingLoads').querySelectorAll('[data-load-checks]').forEach(button => button.addEventListener('click', async () => {
      try {
        const history = await api(`/api/backhaul/loads/${encodeURIComponent(button.dataset.loadChecks)}/checks`);
        byId('auditDetails').innerHTML = history.map(check =>
          `<div class="support-item"><strong>${escapeHtml(check.result)} · ${escapeHtml(new Date(check.checkedAt).toLocaleString())}</strong>
          <span>${escapeHtml(check.reasons)} · ${escapeHtml(check.facts)}</span></div>`
        ).join('') || '<p class="field-note">No compliance checks recorded.</p>';
      } catch (error) {
        byId('auditDetails').textContent = `Could not load compliance history: ${error.message}`;
      }
    }));
    byId('activeOffers').innerHTML = activeOffers.length ? activeOffers.map(offer => {
      const actions = offer.status === 'COUNTERED'
        ? `<button class="button button-primary" data-counter-decision="ACCEPT" data-id="${escapeHtml(offer.id)}">Accept counter</button>
           <button class="button button-quiet" data-counter-decision="DECLINE" data-id="${escapeHtml(offer.id)}">Decline counter</button>` : '';
      return `<div class="support-item"><strong>${escapeHtml(offer.status)} · $${escapeHtml(offer.offeredRate)}</strong>
        <span>Offer ${escapeHtml(offer.id)} · expires ${escapeHtml(new Date(offer.expiresAt).toLocaleString())}
        ${offer.counterRate == null ? '' : ` · shipper counter $${escapeHtml(offer.counterRate)}`}</span>${actions}</div>`;
    }).join('') : '<p class="field-note">No active offers.</p>';
    byId('activeOffers').querySelectorAll('[data-counter-decision]').forEach(button => button.addEventListener('click', async () => {
      try {
        const updated = await api(`/api/backhaul/offers/${encodeURIComponent(button.dataset.id)}/counter-decision`, {
          method: 'POST', body: JSON.stringify({ decision: button.dataset.counterDecision })
        });
        setMessage('offerMessage', updated.status === 'EXPIRED'
          ? 'Counteroffer expired because the matching conditions changed.'
          : `Counteroffer decision recorded: ${updated.status}.`, updated.status === 'EXPIRED' ? 'error' : 'success');
        await loadDispatchData();
      } catch (error) {
        setMessage('offerMessage', `Could not respond to counteroffer: ${error.message}`, 'error');
      }
    }));
  }

  function applyPreferences(preferences) {
    document.documentElement.dataset.theme = preferences.theme;
    document.body.classList.toggle('compact-workspace', preferences.layout === 'compact');
  }

  function populateSiteConfiguration(configuration) {
    const values = {
      siteBrandName: configuration.brandName,
      siteLogoUrl: configuration.logoUrl,
      siteAccentColor: configuration.accentColor,
      siteLandingHeading: configuration.landingHeading,
      siteLandingCopy: configuration.landingCopy,
      siteWorkspaceHeading: configuration.workspaceHeading,
      siteWorkspaceCopy: configuration.workspaceCopy,
      siteFooterMessage: configuration.footerMessage,
      siteLayoutWidth: configuration.layoutWidth
    };
    Object.entries(values).forEach(([id, value]) => { byId(id).value = value; });
  }

  async function init() {
    identity = await requireRole(['ADMIN', 'DISPATCHER', 'CUSTOMER', 'COURIER']);
    if (!identity) return;
    const siteConfiguration = await window.siteConfigurationReady;
    let preferences = { theme: 'light', layout: 'comfortable' };
    try {
      preferences = await api('/api/preferences');
    } catch (error) {
      setMessage('pageMessage', `Could not load preferences: ${error.message}`, 'error');
    }
    byId('preferenceTheme').value = preferences.theme;
    byId('preferenceLayout').value = preferences.layout;
    applyPreferences(preferences);
    byId('accountName').textContent = identity.name || identity.username;
    byId('signOutButton').addEventListener('click', signOut);
    const preferencesDialog = byId('preferencesDialog');
    byId('preferencesButton').addEventListener('click', () => preferencesDialog.showModal());
    byId('closePreferences').addEventListener('click', () => preferencesDialog.close());
    byId('preferencesForm').addEventListener('submit', async event => {
      event.preventDefault();
      const saveButton = event.currentTarget.querySelector('button[type="submit"]');
      saveButton.disabled = true;
      try {
        const saved = await api('/api/preferences', {
          method: 'PUT',
          body: JSON.stringify({
            theme: byId('preferenceTheme').value,
            layout: byId('preferenceLayout').value
          })
        });
        applyPreferences(saved);
        setMessage('preferencesMessage', 'Preferences saved to your account.', 'success');
      } catch (error) {
        setMessage('preferencesMessage', `Could not save preferences: ${error.message}`, 'error');
      } finally {
        saveButton.disabled = false;
      }
    });
    const canPostLoads = ['ADMIN', 'DISPATCHER', 'CUSTOMER'].includes(identity.role);
    byId('shipperPanel').hidden = !canPostLoads;
    byId('driverPanel').hidden = identity.role !== 'COURIER';
    byId('dispatchPanel').hidden = !['ADMIN', 'DISPATCHER'].includes(identity.role);
    if (['ADMIN', 'DISPATCHER'].includes(identity.role)) {
      byId('workspaceEyebrow').textContent = 'DISPATCH MATCHING';
      byId('workspaceTitle').textContent = siteConfiguration?.workspaceHeading || 'Visual Deck Builder';
    }
    byId('loadShipperEmailField').hidden = identity.role === 'CUSTOMER';
    byId('myLoads').hidden = identity.role !== 'CUSTOMER';
    byId('myOffers').hidden = identity.role !== 'CUSTOMER';

    if (canPostLoads) {
      const temperatureField = byId('loadTemperature');
      const updateTemperatureField = () => {
        const refrigerated = byId('loadFreightType').value === 'Refrigerated';
        temperatureField.disabled = !refrigerated;
        if (!refrigerated) temperatureField.value = '';
      };
      byId('loadFreightType').addEventListener('change', updateTemperatureField);
      updateTemperatureField();
      byId('loadDangerousGoods').addEventListener('change', event => {
        const classField = byId('dangerousGoodsClassField');
        classField.hidden = !event.target.checked;
        byId('loadDangerousGoodsClass').required = event.target.checked;
      });
      byId('loadForm').addEventListener('submit', async event => {
        event.preventDefault();
        const body = {
          description: byId('loadDescription').value.trim(),
          freightType: byId('loadFreightType').value,
          equipment: byId('loadEquipment').value,
          temperatureC: byId('loadTemperature').value === '' ? null : Number(byId('loadTemperature').value),
          palletCount: Number(byId('loadPalletCount').value),
          dangerousGoods: byId('loadDangerousGoods').checked,
          dangerousGoodsClass: byId('loadDangerousGoods').checked
            ? byId('loadDangerousGoodsClass').value.trim() : null,
          origin: byId('loadOrigin').value.trim(),
          destination: byId('loadDestination').value.trim(),
          weightKg: Number(byId('loadWeight').value),
          heightCm: Number(byId('loadHeight').value),
          widthCm: Number(byId('loadWidth').value),
          lengthCm: Number(byId('loadLength').value),
          pickupAt: new Date(byId('loadPickup').value).toISOString(),
          pickupWindowEnd: new Date(byId('loadPickupWindowEnd').value).toISOString(),
          deliveryWindowStart: new Date(byId('loadDeliveryWindowStart').value).toISOString(),
          deliverBy: new Date(byId('loadDeliverBy').value).toISOString(),
          requestedRate: Number(byId('loadRate').value),
          massAccurate: byId('attestMass').checked,
          scheduleSafe: byId('attestSchedule').checked,
          primaryDutyAcknowledged: byId('attestPrimaryDuty').checked,
          ...(identity.role === 'CUSTOMER' ? {} : { shipperEmail: byId('loadShipperEmail').value.trim() })
        };
        try {
          const created = await api('/api/backhaul/loads', { method: 'POST', body: JSON.stringify(body) });
          const awaitingReview = created.status === 'PENDING_REVIEW';
          setMessage('loadMessage', awaitingReview
            ? 'Load submitted for dispatcher review.' : 'Load saved on hold because required CoR declarations were not confirmed.',
          awaitingReview ? 'success' : 'error');
          if (identity.role === 'CUSTOMER') await loadShipperData();
          else await loadDispatchData();
        } catch (error) {
          setMessage('loadMessage', `Could not post load: ${error.message}`, 'error');
        }
      });
      if (identity.role === 'CUSTOMER') await loadShipperData();
    }

    if (identity.role === 'COURIER') {
      byId('fatigueForm').addEventListener('submit', async event => {
        event.preventDefault();
        try {
          await api('/api/backhaul/fatigue', { method: 'POST', body: JSON.stringify({
            hoursOption: byId('fatigueHoursOption').value,
            availableWorkHours24h: Number(byId('available24h').value),
            availableWorkHours7d: Number(byId('available7d').value),
            hoursUntilRest: Number(byId('hoursUntilRest').value),
            fitToDrive: byId('fitToDrive').checked,
            workDiaryReference: byId('workDiaryReference').value.trim()
          }) });
          setMessage('fatigueMessage', 'Availability recorded. Dispatch can use it for matching for up to one hour.', 'success');
        } catch (error) {
          setMessage('fatigueMessage', `Could not record availability: ${error.message}`, 'error');
        }
      });
    }

    if (['ADMIN', 'DISPATCHER'].includes(identity.role)) {
      byId('accountAdmin').hidden = identity.role !== 'ADMIN';
      byId('deckVehicles').addEventListener('click', event => {
        const button = event.target.closest('[data-deck-truck]');
        if (!button) return;
        selectedTruckId = button.dataset.deckTruck;
        renderDeckBuilder();
      });
      byId('deckMap').addEventListener('click', event => {
        const button = event.target.closest('[data-deck-slot]');
        if (!button) return;
        const index = Number(button.dataset.deckSlot);
        deckSlots[index] = !deckSlots[index];
        renderDeckBuilder();
      });
      byId('deckTailgate').addEventListener('change', event => {
        event.target.nextElementSibling.nextElementSibling.textContent = event.target.checked ? 'On' : 'Off';
      });
      byId('deckSideCurtain').addEventListener('change', event => {
        event.target.nextElementSibling.nextElementSibling.textContent = event.target.checked ? 'On' : 'Off';
      });
      byId('publishDeckButton').addEventListener('click', async () => {
        const origin = byId('deckOrigin').value.trim();
        const destination = byId('deckDestination').value.trim();
        const truck = trucks.find(item => item.courierId === selectedTruckId && item.active);
        if (!truck) {
          setMessage('deckMessage', 'Choose an active truck profile before publishing.', 'error');
          return;
        }
        if (!origin || !destination) {
          setMessage('deckMessage', 'Enter both an origin and a destination.', 'error');
          return;
        }
        if (!deckSlots.some(loaded => !loaded)) {
          setMessage('deckMessage', 'Mark at least one pallet position open before publishing.', 'error');
          return;
        }
        const button = byId('publishDeckButton');
        button.disabled = true;
        try {
          await api('/api/backhaul/empty-legs', {
            method: 'POST',
            body: JSON.stringify({ courierId: truck.courierId, origin, destination })
          });
          setMessage('deckMessage',
            'Empty leg published. Deck positions are not saved; choose an open load in matching tools below.',
            'success');
          try {
            await loadDispatchData();
          } catch (error) {
            setMessage('deckMessage',
              `Empty leg published, but matching tools could not refresh: ${error.message}`, 'error');
          }
        } catch (error) {
          setMessage('deckMessage', `Could not publish empty leg: ${error.message}`, 'error');
        } finally {
          button.disabled = !trucks.some(item => item.courierId === selectedTruckId && item.active);
        }
      });
      if (identity.role === 'ADMIN') {
        byId('driverApplicationsAdmin').hidden = false;
        byId('siteCustomizationAdmin').hidden = false;
        if (siteConfiguration) {
          populateSiteConfiguration(siteConfiguration);
        } else {
          setMessage('siteConfigurationMessage', 'Could not load site settings. Check the server and reload this page.', 'error');
        }
        byId('siteConfigurationForm').addEventListener('submit', async event => {
          event.preventDefault();
          const button = event.currentTarget.querySelector('button[type="submit"]');
          button.disabled = true;
          try {
            const updated = await api('/api/site-config', {
              method: 'PUT',
              body: JSON.stringify({
                brandName: byId('siteBrandName').value.trim(),
                logoUrl: byId('siteLogoUrl').value.trim(),
                accentColor: byId('siteAccentColor').value,
                landingHeading: byId('siteLandingHeading').value.trim(),
                landingCopy: byId('siteLandingCopy').value.trim(),
                workspaceHeading: byId('siteWorkspaceHeading').value.trim(),
                workspaceCopy: byId('siteWorkspaceCopy').value.trim(),
                footerMessage: byId('siteFooterMessage').value.trim(),
                layoutWidth: byId('siteLayoutWidth').value
              })
            });
            window.applySiteConfiguration(updated);
            byId('workspaceTitle').textContent = updated.workspaceHeading;
            setMessage('siteConfigurationMessage', 'Site settings saved for all users.', 'success');
          } catch (error) {
            setMessage('siteConfigurationMessage', `Could not save site settings: ${error.message}`, 'error');
          } finally {
            button.disabled = false;
          }
        });
        const refreshApplications = async () => {
          try {
            await loadDriverApplications();
          } catch (error) {
            setMessage('driverApplicationsMessage', `Could not load driver applications: ${error.message}`, 'error');
          }
        };
        byId('refreshDriverApplications').addEventListener('click', refreshApplications);
        byId('driverApplications').addEventListener('click', async event => {
          const button = event.target.closest('[data-driver-decision]');
          if (!button) return;
          const decision = button.dataset.driverDecision;
          if (!window.confirm(`${decision === 'APPROVE' ? 'Approve' : 'Reject'} this application? The submitted details will be deleted and the driver will not be notified automatically.`)) return;
          button.disabled = true;
          try {
            await api(`/api/admin/driver-applications/${encodeURIComponent(button.dataset.driverId)}/review`, {
              method: 'POST', body: JSON.stringify({ decision })
            });
            setMessage('driverApplicationsMessage', `Application ${decision === 'APPROVE' ? 'approved' : 'rejected'}. Contact the driver about the outcome.`, 'success');
            await refreshApplications();
          } catch (error) {
            setMessage('driverApplicationsMessage', `Could not review application: ${error.message}`, 'error');
          } finally {
            button.disabled = false;
          }
        });
        await refreshApplications();
        byId('accountForm').addEventListener('submit', async event => {
          event.preventDefault();
          const role = byId('accountRole').value;
          const username = byId('accountUsername').value.trim();
          try {
            await api(`/api/admin/${role}`, { method: 'POST', body: JSON.stringify({
              ...(role === 'couriers' ? { courierId: username } : { username }),
              password: byId('accountPassword').value
            }) });
            byId('accountPassword').value = '';
            setMessage('accountMessage', 'Account created.', 'success');
          } catch (error) {
            setMessage('accountMessage', `Could not create account: ${error.message}`, 'error');
          }
        });
      }
      byId('emptyLegForm').addEventListener('submit', async event => {
        event.preventDefault();
        try {
          await api('/api/backhaul/empty-legs', { method: 'POST', body: JSON.stringify({
            courierId: byId('legCourierId').value.trim(),
            origin: byId('legOrigin').value.trim(),
            destination: byId('legDestination').value.trim()
          }) });
          setMessage('legMessage', 'Empty leg created.', 'success');
          await loadDispatchData();
        } catch (error) {
          setMessage('legMessage', `Could not create empty leg: ${error.message}`, 'error');
        }
      });
      byId('refreshMatching').addEventListener('click', () => loadDispatchData().catch(error =>
        setMessage('offerMessage', `Could not refresh matching: ${error.message}`, 'error')));
      byId('truckForm').addEventListener('submit', async event => {
        event.preventDefault();
        const n = id => Number(byId(id).value);
        const courierId = byId('truckCourierId').value.trim();
        try {
          await api(`/api/backhaul/trucks/${encodeURIComponent(courierId)}`, {
            method: 'PUT', body: JSON.stringify({
              equipment: byId('truckEquipment').value.trim(), homeBase: byId('truckHomeBase').value.trim(),
              tareKg: n('truckTare'), combinationTareKg: n('truckCombinationTare'),
              gvmKg: n('truckGvm'), gcmKg: n('truckGcm'),
              payloadKg: n('truckPayload'), maxHeightCm: n('truckHeight'), maxWidthCm: n('truckWidth'),
              maxLengthCm: n('truckLength'), active: byId('truckActive').checked
            })
          });
          setMessage('truckMessage', 'Truck profile saved.', 'success');
          await loadDispatchData();
        } catch (error) {
          setMessage('truckMessage', `Could not save truck: ${error.message}`, 'error');
        }
      });
      byId('rateForm').addEventListener('submit', async event => {
        event.preventDefault();
        try {
          await api('/api/backhaul/rate-floors', { method: 'PUT', body: JSON.stringify({
            origin: byId('rateOrigin').value.trim(), destination: byId('rateDestination').value.trim(),
            minimumRate: Number(byId('minimumRate').value)
          }) });
          setMessage('rateMessage', 'Lane rate floor saved and recorded in rate history.', 'success');
          await loadDispatchData();
        } catch (error) {
          setMessage('rateMessage', `Could not save rate floor: ${error.message}`, 'error');
        }
      });
      byId('offerForm').addEventListener('submit', async event => {
        event.preventDefault();
        try {
          const result = await api('/api/backhaul/offers', { method: 'POST', body: JSON.stringify({
            loadId: byId('offerLoad').value,
            emptyLegId: byId('offerEmptyLeg').value,
            offeredRate: Number(byId('offerRate').value),
            plannedWorkHours: Number(byId('plannedWorkHours').value),
            expectedElapsedHours: Number(byId('expectedElapsedHours').value),
            routeAccessReference: byId('routeAccessReference').value.trim(),
            expiresAt: new Date(byId('offerExpiry').value).toISOString()
          }) });
          setMessage('offerMessage', result.result === 'CHECKS_PASSED'
            ? `Checks passed and offer ${result.offer.id} was created. ${result.reasons.join(' ')}`
            : `Offer blocked: ${result.reasons.join(' ')}`, result.result === 'CHECKS_PASSED' ? 'success' : 'error');
          await loadDispatchData();
        } catch (error) {
          setMessage('offerMessage', `Could not check or create offer: ${error.message}`, 'error');
        }
      });
      await loadDispatchData();
    }
  }

  init().catch(error => {
    console.error('Backhaul page failed to initialize.', error);
    setMessage('pageMessage', `Could not load workspace: ${error.message}`, 'error');
  });
})();
