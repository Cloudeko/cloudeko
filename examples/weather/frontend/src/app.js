import { timestampDate } from '@bufbuild/protobuf/wkt';
import { Code, ConnectError, createClient } from '@connectrpc/connect';
import { createGrpcWebTransport } from '@connectrpc/connect-web';
import { WeatherService } from '../gen/dev/cloudeko/example/weather/v1/weather_pb.js';

const places = [
  { name: 'Prague', latitude: 50.08, longitude: 14.42 },
  { name: 'Reykjavik', latitude: 64.15, longitude: -21.94 },
  { name: 'New York', latitude: 40.71, longitude: -74.01 },
  { name: 'Tokyo', latitude: 35.68, longitude: 139.69 },
  { name: 'Sydney', latitude: -33.87, longitude: 151.21 },
];

const weather = createClient(WeatherService, createGrpcWebTransport({ baseUrl: window.location.origin }));
const main = document.querySelector('#main');
const place = document.querySelector('#place');
const temperature = document.querySelector('#temperature');
const summary = document.querySelector('#summary');
const form = document.querySelector('#coordinates');
const locate = document.querySelector('#locate');
const instance = document.querySelector('#instance');
const feed = document.querySelector('#feed');
const feedEmpty = document.querySelector('#feed-empty');
const FEED_LENGTH = 8;
const RETRY_DELAY = 1000;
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
    summary.textContent = 'Finding your location...';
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
  let now;
  try {
    now = await weather.getForecast({ latitude: entry.latitude, longitude: entry.longitude });
  } catch (error) {
    const failure = ConnectError.from(error);
    showError(`The weather service returned ${Code[failure.code]}: ${failure.rawMessage}`);
    return;
  }
  const celsius = now.temperature.unit.includes('F') ? (now.temperature.value - 32) * 5 / 9 : now.temperature.value;
  const clamped = Math.min(40, Math.max(-20, celsius));
  document.documentElement.style.setProperty('--hue', String(290 - (clamped + 20) / 60 * 265));
  temperature.textContent = Math.round(now.temperature.value);
  summary.classList.remove('error');
  summary.textContent = `${now.temperature.value} ${now.temperature.unit} with wind at ${now.windSpeed.value} `
    + `${now.windSpeed.unit}, measured at ${timestampDate(now.measureTime).toISOString().slice(11, 16)} UTC`
    + `${now.cached ? ', kept by the weather service from an earlier request' : ''}.`;
  instance.textContent = `Answered by weather version ${now.serviceVersion}, process ${now.serviceProcessId}.`;
  main.setAttribute('aria-busy', 'false');
}

function showError(message) {
  temperature.textContent = '-';
  summary.classList.add('error');
  summary.textContent = message;
  main.setAttribute('aria-busy', 'false');
}

function showFetched(forecast) {
  const known = places.find((entry) => entry.latitude === forecast.latitude && entry.longitude === forecast.longitude);
  const fetchTime = timestampDate(forecast.fetchTime);
  const item = document.createElement('li');
  const name = document.createElement('strong');
  name.textContent = known ? known.name : `${forecast.latitude}, ${forecast.longitude}`;
  const reading = document.createElement('span');
  reading.textContent = `${forecast.temperature.value} ${forecast.temperature.unit}, wind `
    + `${forecast.windSpeed.value} ${forecast.windSpeed.unit}`;
  const time = document.createElement('time');
  time.dateTime = fetchTime.toISOString();
  time.textContent = fetchTime.toLocaleTimeString();
  item.append(name, reading, time);
  feed.prepend(item);
  feed.querySelectorAll(`li:nth-child(n + ${FEED_LENGTH + 1})`).forEach((old) => old.remove());
  feedEmpty.hidden = true;
}

// The stream ends when the weather service or the proxy closes it, so the page opens it again.
async function followForecasts() {
  for (;;) {
    try {
      for await (const forecast of weather.streamForecasts({})) {
        showFetched(forecast);
      }
    } catch (error) {
      console.warn(`The stream of forecasts ended: ${ConnectError.from(error).message}`);
    }
    await new Promise((resolve) => setTimeout(resolve, RETRY_DELAY));
  }
}

followForecasts();
show(places[0]);
