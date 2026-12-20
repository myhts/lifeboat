// Middle column: the plan card, drawn by code from the current plan.
const ACTION_LABELS = {
  COME: 'Come to the airport',
  WAIT_AT_HOME: 'Wait at home',
  CANCELLED: 'Cancelled',
  TRAVEL_LATER: 'Travelling later',
};

function time(isoDateTime) {
  return isoDateTime ? isoDateTime.slice(11, 16) : '';
}

function line(className, text) {
  const el = document.createElement('div');
  el.className = className;
  el.textContent = text;
  return el;
}

export function resetPlan() {
  const card = document.getElementById('plan-card');
  card.hidden = true;
  card.replaceChildren();
}

export function renderPlan(plan) {
  const card = document.getElementById('plan-card');
  if (!plan) {
    resetPlan();
    return;
  }
  card.replaceChildren();
  card.hidden = false;
  card.appendChild(line('plan-title', 'Your plan'));
  card.appendChild(line('plan-action', ACTION_LABELS[plan.action] || plan.action));
  if (plan.seat) {
    card.appendChild(line('plan-seat', 'Seat ' + plan.seat.id + ' · ' + plan.seat.carrier + ' ' +
      plan.seat.flightNumber + ' to ' + plan.seat.destination + ' at ' + time(plan.seat.departure)));
  } else {
    card.appendChild(line('plan-seat', 'No seat held'));
  }
  card.appendChild(line('plan-next', plan.nextUpdateAt
    ? 'Next update at ' + time(plan.nextUpdateAt)
    : 'No further update scheduled'));
  if (plan.owed) {
    card.appendChild(line('plan-owed', 'Owed: £' + plan.owed + ' (sample rules)'));
  }
}
