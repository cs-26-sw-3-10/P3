// Kalendersiden (templates/calendar.html): FullCalendar, booking og administration af aftaler.
// Aftalerne hentes og gemmes via /kalender/aftaler (se CalendarController).
// Kræver, at FullCalendar er indlæst først, og at siden har et skjult felt med id="csrfToken".

document.addEventListener('DOMContentLoaded', function() {

  const calendarEl = document.getElementById('calendar');
  // Aftalen, der vises i sidepanelet (FullCalendar-objektet og dets id)
  let selectedAppointment = null;
  let selectedId = null;


function addViewIcons() {

  const icons = [
[
  '.fc-dayGridMonth-button',
  '<rect x="3" y="4" width="18" height="18" rx="2"/><path d="M8 2v4M16 2v4M3 10h18M8 14h.01M12 14h.01M16 14h.01M8 18h.01M12 18h.01"/>'
],
[
  '.fc-timeGridWeek-button',
  '<rect x="3" y="4" width="18" height="18" rx="2"/><path d="M8 2v4M16 2v4M3 10h18M7 14h10M7 18h10"/>'
],
[
  '.fc-timeGridDay-button',
  '<rect x="3" y="4" width="18" height="18" rx="2"/><path d="M8 2v4M16 2v4M3 10h18"/>'
]
  ];

  icons.forEach(function([selector, drawing]) {
const button = calendarEl.querySelector(selector);

// Undgå at tilføje samme ikon flere gange
if (!button || button.querySelector('.kst-view-icon')) return;

button.insertAdjacentHTML('afterbegin', `
  <svg class="kst-view-icon"
       viewBox="0 0 24 24"
       fill="none"
       stroke="currentColor"
       stroke-width="2"
       stroke-linecap="round"
       stroke-linejoin="round"
       aria-hidden="true">
    ${drawing}
  </svg>
`);
  });
}


  // Beregner ISO-ugenummeret ud fra en dato
  function getISOWeek(date) {
    const d = new Date(Date.UTC(
      date.getFullYear(),
      date.getMonth(),
      date.getDate()
    ));

    d.setUTCDate(d.getUTCDate() + 4 - (d.getUTCDay() || 7));

    const yearStart = new Date(Date.UTC(d.getUTCFullYear(), 0, 1));

    return Math.ceil((((d - yearStart) / 86400000) + 1) / 7);
  }

  // ------------------------------------------------------------ hjælpefunktioner

  // CSRF-token, som skal sendes med, når der gemmes
  const csrf = document.getElementById('csrfToken');

  // Sender en POST til serveren. Giver svaret som JSON (eller null),
  // eller kaster en fejl med serverens besked, fx "Tidspunktet overlapper en anden aftale."
  async function post(url, data) {
    const body = new URLSearchParams(data || {});
    body.append(csrf.name, csrf.value);

    const response = await fetch(url, {
      method: 'POST',
      body: body,
      headers: { 'Accept': 'application/json' }
    });

    if (response.ok) {
      return response.status === 204 ? null : response.json();
    }

    let message = 'Der skete en fejl. Prøv igen.';
    try {
      const json = await response.json();
      if (json.error) message = json.error;
    } catch (e) {
      // svaret var ikke JSON
    }
    throw new Error(message);
  }

  function pad(n) {
    return String(n).padStart(2, '0');
  }

  // Dato og tid i det format, som <input type="date"> og <input type="time"> bruger
  function toDateInput(d) {
    return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
  }

  function toTimeInput(d) {
    return `${pad(d.getHours())}:${pad(d.getMinutes())}`;
  }

  // Kalenderen viser 08-17. Ligger der aftaler før eller efter, udvides visningen,
  // så de kan ses; ellers vises de faste timer.
  const DEFAULT_FIRST_HOUR = 8;
  const DEFAULT_LAST_HOUR = 17;

  function fitHours(events) {
    let first = DEFAULT_FIRST_HOUR;
    let last = DEFAULT_LAST_HOUR;

    events.forEach(function(e) {
      if (!e.start) return;
      const end = e.end || e.start;
      first = Math.min(first, e.start.getHours());
      last = Math.max(last, end.getHours() + (end.getMinutes() > 0 ? 1 : 0));
    });

    const minTime = pad(first) + ':00:00';
    const maxTime = pad(last) + ':00:00';

    if (calendar.getOption('slotMinTime') !== minTime) calendar.setOption('slotMinTime', minTime);
    if (calendar.getOption('slotMaxTime') !== maxTime) calendar.setOption('slotMaxTime', maxTime);
  }


  // ------------------------------------------------------------ kalenderen

  const calendar = new FullCalendar.Calendar(calendarEl, {

    // Generelle indstillinger
    initialView: 'timeGridWeek',
    locale: 'da',
    firstDay: 1,
    hiddenDays: [0], // mandag til lørdag; søndag vises ikke
    height: 'auto',
    expandRows: true,
    nowIndicator: true,
    allDaySlot: false,

    // Tillad at markere et tidsrum med musen
    selectable: true,
    selectMirror: true,
    selectOverlap: false,
    snapDuration: '00:10:00',

    select: function(info) {
        if (info.allDay) return;

        // Åbn booking med det valgte starttidspunkt
        openBooking(info.start, info.start);

        // Udfyld sluttidspunktet fra markeringen
        bookingEndTime.value = toTimeInput(info.end);

        // Fjern markeringen
        calendar.unselect();
    },


    // Tillad at flytte eksisterende aftaler
    editable: true,

    // Varigheden ændres ikke ved at trække i kanten
    eventDurationEditable: false,

    // Undgå at lægge aftaler oven på hinanden
    eventOverlap: false,

    // Bestem hvor aftaler må flyttes hen
    eventAllow: function(dropInfo, draggedEvent) {
        const start = dropInfo.start;
        const end = dropInfo.end;

        // Kun planlagte aftaler kan flyttes
        if (draggedEvent.extendedProps.status !== 'Planlagt') {
            return false;
        }

        // Ingen heldagsaftaler eller søndage
        if (dropInfo.allDay || !start || !end ||
            start.getDay() === 0 ||
            start.toDateString() !== end.toDateString()) {
            return false;
        }

        const date = toDateInput(start);

        return (
            start >= new Date(`${date}T06:00`) &&
            end <= new Date(`${date}T21:45`)
        );
    },


    // Tidsintervaller. Udvides af fitHours, hvis der er aftaler udenfor.
    slotMinTime: '08:00:00',
    slotMaxTime: '17:00:00',
    slotDuration: '00:30:00',

    slotLabelFormat: {
      hour: '2-digit',
      minute: '2-digit',
      hour12: false
    },

    // Navigation
    headerToolbar: {
      left: 'prev,next today',
      center: 'title',
      right: 'dayGridMonth,timeGridWeek,timeGridDay'
    },

    buttonText: {
      today: 'I dag',
      month: 'Måned',
      week: 'Uge',
      day: 'Dag'
    },

    // Aftalerne hentes fra databasen for det viste tidsrum (CalendarController)
    events: {
      url: '/kalender/aftaler',
      failure: function() {
        alert('Aftalerne kunne ikke hentes. Prøv at genindlæse siden.');
      }
    },

    // Vis tider før 08 og efter 17, når der er aftaler der, og hold sidepanelet opdateret
    eventsSet: function(events) {
      fitHours(events);
      refreshSelection();
    },

    // Klik på en tom dag eller et tidspunkt: book en tid der
    
dateClick: function(info) {

    // Fjern markering, hvis en aftale er valgt
    if (selectedAppointment) {
        clearSelection();
        patientEdit.hidden = true;
        return;
    }

    // Ellers åbn bookingvinduet
    openBooking(info.date, info.allDay ? null : info.date);
},


    // Ugenummer og datointerval
    datesSet: function(info) {
      addViewIcons();

      const title = calendarEl.querySelector('.fc-toolbar-title');

      if (!title) return;

      // Standardtitel i måned- og dagsvisning
      if (info.view.type !== 'timeGridWeek') {
        title.textContent = info.view.title;
        title.classList.remove('kst-week-title');
        return;
      }

      const week = getISOWeek(info.view.currentStart);

      const lastDay = new Date(info.view.currentEnd);
      lastDay.setDate(lastDay.getDate() - 1);

      const weekText = document.createElement('span');
      weekText.className = 'kst-week-number';
      weekText.textContent = 'Uge ' + week;

      const dateText = document.createElement('small');
      dateText.className = 'kst-week-range';

      dateText.textContent = new Intl.DateTimeFormat('da-DK', {
        day: 'numeric',
        month: 'long',
        year: 'numeric'
      }).formatRange(info.view.currentStart, lastDay);

      title.replaceChildren(weekText, dateText);
      title.classList.add('kst-week-title');
    },

    // CSS-klasser baseret på aftalens status, og om den er valgt i sidepanelet
    eventClassNames: function(info) {
      const status = info.event.extendedProps.status;
      const classes = ['kst-event'];

      if (status === 'Færdig') classes.push('kst-done');
      if (status === 'Aflyst') classes.push('kst-cancelled');
      if (info.event.id === selectedId) classes.push('kst-selected');

      // Mørkegrøn hvis aftalen har en patient
const patientId = info.event.extendedProps.patientId;

if (patientId !== null &&
    patientId !== undefined &&
    patientId !== '') {
    classes.push('kst-has-patient');
}

      return classes;
    },

    // Opbygning af aftalekort
    eventContent: function(info) {
      const card = document.createElement('div');
      card.className = 'kst-card';

      const time = document.createElement('div');
      time.className = 'kst-card-time';
      time.textContent = info.timeText;

      const patient = document.createElement('div');
      patient.className = 'kst-card-patient';
      patient.textContent = info.event.title;

      const status = document.createElement('span');
      status.className = 'kst-card-status';
      status.textContent = info.event.extendedProps.status || 'Planlagt';

      card.append(time, patient, status);

      return { domNodes: [card] };
    },

   
    // Klik på en aftale viser sidepanelet
    eventClick: function(info) {
        info.jsEvent.preventDefault();
        selectAppointment(info.event);
    },

    // Når Tina trækker og slipper en aftale
    eventDrop: async function(info) {
        const appointment = info.event;

        const start = appointment.start;
        const end = appointment.end;
        const oldStart = info.oldEvent.start;

        if (!start || !end) {
            info.revert();
            return;
        }

        const date = toDateInput(start);
        const time = toTimeInput(start);
        const minutes = Math.round((end - start) / 60000);

        const oldDate = oldStart.toLocaleDateString('da-DK');
        const newDate = start.toLocaleDateString('da-DK');

        // Bed Tina bekræfte flytningen
        
const dialog = document.getElementById('moveConfirmDialog');

// Udfyld information om flytningen
document.getElementById('moveConfirmPatient').textContent =
    `Er du sikker på, at du vil flytte ${appointment.title}?`;

document.getElementById('moveConfirmFrom').textContent =
    `${oldDate} kl. ${toTimeInput(oldStart)}`;

document.getElementById('moveConfirmTo').textContent =
    `${newDate} kl. ${time}`;

// Åbn vores eget bekræftelsesvindue
dialog.returnValue = 'cancel';

const confirmed = await new Promise(resolve => {
    dialog.addEventListener('close', function() {
        resolve(dialog.returnValue === 'confirm');
    }, { once: true });

    dialog.showModal();
});


        // Annuller: flyt aftalen tilbage
        if (!confirmed) {
            info.revert();
            return;
        }

        // Gem flytningen i databasen
        try {
            await post(
                `/kalender/aftaler/${appointment.id}/flyt`,
                {
                    date: date,
                    time: time,
                    minutes: minutes
                }
            );

            // Hent de gemte aftaler igen
            calendar.refetchEvents();

        } catch (error) {
            // Flyt tilbage, hvis serveren afviser
            info.revert();

            window.alert(
                'Aftalen kunne ikke flyttes: ' + error.message
            );
        }
    }

  });


  // ------------------------------------------------------------ sidepanel med valgt aftale

  const panelEmpty = document.getElementById('panelEmpty');
  const panelContent = document.getElementById('panelContent');
  const panelError = document.getElementById('panelError');
  const deleteLink = document.getElementById('startDeleteAppointment');
  const deleteWarning = document.getElementById('deleteWarning');
  const statusButtons = document.querySelectorAll('.status-button');

  const STATUS_CLASS = { 'Planlagt': 'planned', 'Færdig': 'done', 'Aflyst': 'cancelled' };

  function formatTime(d) {
    return d.toLocaleTimeString('da-DK', { hour: '2-digit', minute: '2-digit' });
  }

  // Viser aftalen i panelet og markerer den i kalenderen
  function selectAppointment(event) {
    const previous = selectedAppointment;
    selectedAppointment = event;
    selectedId = event.id;

    // Tegn den gamle og den nye aftale igen, så markeringen (kst-selected fra
    // eventClassNames) flytter med
    if (previous && previous !== event) previous.setProp('classNames', []);
    event.setProp('classNames', []);

    deleteWarning.hidden = true;
    deleteLink.hidden = false;
    panelError.hidden = true;
    closeMoveForm();
    showAppointment();

    // På en smal skærm ligger panelet under kalenderen: rul ned til det
    if (window.matchMedia('(max-width: 1100px)').matches) {
      document.getElementById('appointmentPanel').scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    }
  }

  // Udfylder panelet med den valgte aftale
  function showAppointment() {
    const event = selectedAppointment;
    if (!event) {
      panelContent.hidden = true;
      panelEmpty.hidden = false;
      return;
    }

    const start = event.start;
    const end = event.end;
    const date = start.toLocaleDateString('da-DK', { weekday: 'long', day: 'numeric', month: 'long' });
    const status = event.extendedProps.status || 'Planlagt';
    const reminder = event.extendedProps.reminder;

    document.getElementById('panelPatient').textContent = event.title;
    document.getElementById('panelTime').textContent =
      `${date} · ${formatTime(start)}${end ? '–' + formatTime(end) : ''}`;

    const statusEl = document.getElementById('panelStatus');
    statusEl.textContent = status;
    statusEl.className = 'panel-status ' + (STATUS_CLASS[status] || 'planned');

    const reminderEl = document.getElementById('panelReminder');
    reminderEl.textContent = reminder || '';
    reminderEl.hidden = !reminder;

    document.getElementById('panelJournal').href = `/patienter/${event.extendedProps.patientId}`;

    statusButtons.forEach(function(button) {
      const current = button.dataset.status === status;
      button.classList.toggle('current', current);
      button.disabled = current;
    });

    // Kun planlagte aftaler kan flyttes
    const canMove = status === 'Planlagt';
    if (!canMove) moveForm.hidden = true;
    moveButton.hidden = !canMove || !moveForm.hidden;

    panelEmpty.hidden = true;
    panelContent.hidden = false;
  }

  
function clearSelection() {
    const previous = selectedAppointment;

    selectedAppointment = null;
    selectedId = null;

    // Opdater den tidligere aftales markering
    if (previous && calendar.getEventById(previous.id)) {
        previous.setProp('classNames', []);
    }

    // Skjul evt. åbne handlinger
    deleteWarning.hidden = true;
    deleteLink.hidden = false;
    panelError.hidden = true;
    closeMoveForm();

    // Vis den tomme tilstand i sidepanelet
    showAppointment();
}


  function showPanelError(message) {
    panelError.textContent = message;
    panelError.hidden = false;
  }

  // Når aftalerne hentes igen (fx efter en booking), er der nye aftaleobjekter. Find den
  // valgte igen, så panelet viser det, serveren har gemt. Er den ikke i den viste uge,
  // bliver panelet stående med aftalen.
  function refreshSelection() {
    if (!selectedId) return;
    const event = calendar.getEventById(selectedId);
    if (event) {
      selectedAppointment = event;
      showAppointment();
    }
  }

  // Skift status: gemmes med det samme
  statusButtons.forEach(function(button) {
    button.addEventListener('click', async function() {
      if (!selectedAppointment) return;
      const status = button.dataset.status;
      panelError.hidden = true;

      try {
        await post(`/kalender/aftaler/${selectedAppointment.id}/status`, { status: status });
      } catch (e) {
        showPanelError(e.message);
        return;
      }
      selectedAppointment.setExtendedProp('status', status);
      showAppointment();
      // Hent igen, så påmindelsesteksten også passer til den nye status
      calendar.refetchEvents();
    });
  });

  // ------------------------------------------------------------ flyt aftale

  const moveButton = document.getElementById('startMoveAppointment');
  const moveForm = document.getElementById('moveForm');
  const moveDate = document.getElementById('moveDate');
  const moveTime = document.getElementById('moveTime');
  const moveEndTime = document.getElementById('moveEndTime');

  // Åbner formularen udfyldt med aftalens nuværende dato, tid og varighed
  
    moveButton.addEventListener('click', function() {
    const event = selectedAppointment;
    if (!event) return;

    // Udfyld nuværende dato og starttidspunkt
    moveDate.value = toDateInput(event.start);
    moveTime.value = toTimeInput(event.start);

    // Udfyld nuværende sluttidspunkt
    const end = event.end ||
        new Date(event.start.getTime() + 60 * 60000);

    moveEndTime.value = toTimeInput(end);

    panelError.hidden = true;
    moveButton.hidden = true;
    moveForm.hidden = false;
    moveDate.focus();
});


  function closeMoveForm() {
    moveForm.hidden = true;
    moveButton.hidden = false;
  }

  document.getElementById('cancelMoveAppointment').addEventListener('click', function() {
    closeMoveForm();
    showAppointment();
  });

  
  // Gem det nye tidspunkt i databasen
  moveForm.addEventListener('submit', async function(e) {
    e.preventDefault();

    if (!selectedAppointment) return;

    const date = moveDate.value;

    // Hent start- og sluttidspunkt
    const start = new Date(`${date}T${moveTime.value}`);
    const end = new Date(`${date}T${moveEndTime.value}`);

    // Beregn varigheden i minutter
    const minutes = (end - start) / 60000;

    // Kontrollér at sluttidspunktet ligger efter start
    if (!Number.isFinite(minutes) || minutes <= 0) {
      showPanelError(
        'Sluttidspunktet skal være efter starttidspunktet.'
      );
      return;
    }

    // Kontrollér tilladte tidspunkter
    const openingTime = new Date(`${date}T06:00`);
    const closingTime = new Date(`${date}T21:45`);

    if (start < openingTime || end > closingTime) {
      showPanelError(
        'Aftalen skal ligge mellem kl. 06:00 og 21:45.'
      );
      return;
    }

    // Ingen bookinger om søndagen
    if (start.getDay() === 0) {
      showPanelError(
        'Der kan ikke bookes tider om søndagen.'
      );
      return;
    }

    // Gem flytningen i databasen
    try {
      await post(
        `/kalender/aftaler/${selectedAppointment.id}/flyt`,
        {
          date: date,
          time: moveTime.value,
          minutes: minutes
        }
      );
    } catch (err) {
      showPanelError(err.message);
      return;
    }

    // Luk flytteformularen
    panelError.hidden = true;
    closeMoveForm();

    // Opdater kalenderen
    calendar.gotoDate(date);
    calendar.refetchEvents();

  }); // Afslutter moveForm submit


  // Vis bekræftelse før sletning
  deleteLink.addEventListener('click', function() {
    deleteLink.hidden = true;
    deleteWarning.hidden = false;
  });

  // Fortryd sletning
  document.getElementById('cancelDeleteAppointment').addEventListener('click', function() {
    deleteWarning.hidden = true;
    deleteLink.hidden = false;
  });

  // Slet aftalen i databasen
  document.getElementById('confirmDeleteAppointment').addEventListener('click', async function() {
    if (!selectedAppointment) return;

    try {
      await post(`/kalender/aftaler/${selectedAppointment.id}/slet`);
    } catch (e) {
      showPanelError(e.message);
      return;
    }
    selectedAppointment.remove();
    clearSelection();
  });


  // ------------------------------------------------------------ book tid
    
  const bookingDialog = document.getElementById('bookingDialog');
  const bookingForm = document.getElementById('bookingForm');
  const bookingDate = document.getElementById('bookingDate');
  const bookingTime = document.getElementById('bookingTime');
  const bookingEndTime = document.getElementById('bookingEndTime');
  const bookingError = document.getElementById('bookingError');


  // Åbner bookingvinduet med en dato og evt. et tidspunkt udfyldt
  
function openBooking(date, time) {
    bookingForm.reset();

    bookingDate.value = toDateInput(date);
    bookingTime.value = time ? toTimeInput(time) : '09:00';

    // Standardvarighed på 60 minutter
    const start = new Date(
        `${bookingDate.value}T${bookingTime.value}`
    );

    const end = new Date(start.getTime() + 60 * 60000);

    bookingEndTime.value = toTimeInput(end);

    bookingError.hidden = true;
    bookingDialog.showModal();
}


  function showBookingError(message) {
    bookingError.textContent = message;
    bookingError.hidden = false;
  }

  // Knappen "+ Book tid": brug datoen fra den viste kalender
  document.getElementById('openBookingModal').addEventListener('click', function() {
    openBooking(calendar.getDate(), null);
  });

  // Luk bookingvinduet
  document.getElementById('cancelBooking').addEventListener('click', function() {
    bookingDialog.close();
  });

  
  // Opret aftale i databasen
  bookingForm.addEventListener('submit', async function(event) {
    event.preventDefault();

    const date = bookingDate.value;
    const time = bookingTime.value;
    const endTime = bookingEndTime.value;

    // Beregn start- og sluttidspunkt
    const start = new Date(`${date}T${time}`);
    const end = new Date(`${date}T${endTime}`);

    // Beregn behandlingens varighed i minutter
    const minutes = (end - start) / 60000;

    // Kontrollér at sluttidspunktet er efter start
    if (!Number.isFinite(minutes) || minutes <= 0) {
      showBookingError(
        'Sluttidspunktet skal være efter starttidspunktet.'
      );
      return;
    }

    // Kontrollér de tilladte tidspunkter
    const openingTime = new Date(`${date}T06:00`);
    const closingTime = new Date(`${date}T21:45`);

    if (start < openingTime || end > closingTime) {
      showBookingError(
        'Aftalen skal ligge mellem kl. 06:00 og 21:45.'
      );
      return;
    }

    // Der kan ikke bookes om søndagen
    if (start.getDay() === 0) {
      showBookingError(
        'Der kan ikke bookes tider om søndagen.'
      );
      return;
    }

    bookingError.hidden = true;

    
    // Gem aftalen i databasen
    const patientId = document.getElementById('bookingPatient').value;

    try {
        await post('/kalender/aftaler', {
            ...(patientId ? { patientId: patientId } : {}),
            date: date,
            time: time,
            minutes: minutes
        });

    } catch (e) {
        showBookingError(e.message);
        return;
    }

    // Opdater kalenderen med den nye aftale
    calendar.gotoDate(date);
    calendar.refetchEvents();

    // Luk bookingvinduet
    bookingDialog.close();
  });

  // Vis kalenderen, efter alle knapper er registreret
  calendar.render();
  addViewIcons();


/* Fjern markering ved klik uden for kalenderen */
document.addEventListener('click', function(e) {

    // Ingen aftale markeret
    if (!selectedAppointment) return;

    // Klik inde i kalenderen skal ikke fjerne markeringen
    if (e.target.closest('#calendar')) return;

    // Knapper og formularer i sidepanelet skal stadig virke
    if (e.target.closest(
        '#appointmentPanel button, ' +
        '#appointmentPanel a, ' +
        '#appointmentPanel input, ' +
        '#appointmentPanel select, ' +
        '#appointmentPanel form, ' +
        '#appointmentPanel label, dialog'
    )) return;

    // Klik andre steder fjerner markeringen
    clearSelection();

}, true);


// Rediger patient på eksisterende aftale
const patientEdit = document.getElementById('patientEdit');
const patientEditSelect = document.getElementById('patientEditSelect');

document.getElementById('editPatientButton')
    .addEventListener('click', function() {
        if (!selectedAppointment) return;

        // Vælg den nuværende patient
        patientEditSelect.value =
            selectedAppointment.extendedProps.patientId ?? '';

        panelError.hidden = true;
        patientEdit.hidden = false;
    });

// Fortryd ændringen
document.getElementById('cancelPatientEdit')
    .addEventListener('click', function() {
        patientEdit.hidden = true;
    });

// Gem ændringen i databasen
patientEdit.addEventListener('submit', async function(e) {
    e.preventDefault();

    if (!selectedAppointment) return;

    const saveButton = patientEdit.querySelector(
        'button[type="submit"]'
    );

    saveButton.disabled = true;
    panelError.hidden = true;

    try {
        await post(
            `/kalender/aftaler/${selectedAppointment.id}/patient`,
            { patientId: patientEditSelect.value }
        );

        patientEdit.hidden = true;
        calendar.refetchEvents();

    } catch (error) {
        showPanelError(error.message);
    } finally {
        saveButton.disabled = false;
    }
});



  // "Book tid" fra patientjournalen åbner bookingvinduet med det samme
  if (new URLSearchParams(window.location.search).get('book') === '1') {
    openBooking(new Date(), null);
  }

});
