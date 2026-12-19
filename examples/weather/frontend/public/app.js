// Shows the weather now at a place, from the weather service, which the frontend serves under /api. The page's colour
// follows the temperature, as on a weather map.
const places = [
  { name: 'Prague', latitude: 50.08, longitude: 14.42 },
  { name: 'Reykjavík', latitude: 64.15, longitude: -21.94 },
  { name: 'New York', latitude: 40.71, longitude: -74.01 },
  { name: 'Tokyo', latitude: 35.68, longitude: 139.69 },
  { name: 'Sydney', latitude: -33.87, longitude: 151.21 },
];

const main = document.querySelector('#main');
const place = document.querySelector('#place');
const temperature = document.querySelector('#temperature');
const summary = document.querySelector('#summary');
const form = document.querySelector('#coordinates');
const locate = document.querySelector('#locate');
const instance = document.querySelector('#instance');
const buttons = places.map((entry) => {
  const button = document.createElement('button');
  button.type = 'button';
  button.textContent = entry.name;
  button.addEventListener('click', () => show(entry));
  return button;
});
document.querySelector('.places').append(...buttons);

form.addEventListener('submit', (event) => {
  event.preventDefault();
  const latitude = Number(form.latitude.value);
  const longitude = Number(form.longitude.value);
  show({ name: `${latitude.toFixed(2)}, ${longitude.toFixed(2)}`, latitude, longitude });
});

// Browsers give the location only to a secure page: https, or http on localhost.
if (window.isSecureContext && 'geolocation' in navigator) {
  locate.hidden = false;
  locate.addEventListener('click', () => {
    summary.textContent = 'Finding your location…';
    navigator.geolocation.getCurrentPosition(
      (position) => show({ name: 'Your location', latitude: position.coords.latitude, longitude: position.coords.longitude }),
      (error) => showError(error.code === error.PERMISSION_DENIED
        ? 'Location is blocked for this page. Pick a place or enter coordinates.'
        : 'Your location could not be found. Pick a place or enter coordinates.'),
    );
  });
}

async function show(entry) {
  for (const [index, button] of buttons.entries()) {
    button.setAttribute('aria-pressed', String(places[index] === entry));
  }
  form.latitude.value = entry.latitude.toFixed(2);
  form.longitude.value = entry.longitude.toFixed(2);
  place.textContent = entry.name;
  main.setAttribute('aria-busy', 'true');
  const response = await fetch(`/api/weather?latitude=${entry.latitude}&longitude=${entry.longitude}`)
    .catch(() => null);
  if (!response?.ok) {
    showError(response
      ? `The weather service answered ${response.status}: ${(await response.text()).trim()}`
      : 'The frontend did not answer. Check that its instance is running.');
    return;
  }
  const now = await response.json();
  const celsius = now.temperature.unit.includes('F') ? (now.temperature.value - 32) * 5 / 9 : now.temperature.value;
  const clamped = Math.min(40, Math.max(-20, celsius));
  document.documentElement.style.setProperty('--hue', String(290 - (clamped + 20) / 60 * 265));
  temperature.textContent = Math.round(now.temperature.value);
  summary.classList.remove('error');
  summary.textContent = `${now.temperature.value} ${now.temperature.unit} with wind at ${now.windSpeed.value} `
    + `${now.windSpeed.unit}, measured at ${now.time.slice(11)} UTC.`;
  main.setAttribute('aria-busy', 'false');
  showInstance();
}

function showError(message) {
  temperature.textContent = '–';
  summary.classList.add('error');
  summary.textContent = message;
  main.setAttribute('aria-busy', 'false');
}

async function showInstance() {
  const response = await fetch('/api/').catch(() => null);
  if (response?.ok) {
    const info = await response.json();
    instance.textContent = `Answered by weather version ${info.version}, process ${info.pid}.`;
  }
}

show(places[0]);
