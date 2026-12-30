/** Times are milliseconds since 1970, and days are the phone's own. */
export const dayStart = (ms: number, plusDays = 0) => {
  const d = new Date(ms);
  return new Date(d.getFullYear(), d.getMonth(), d.getDate() + plusDays).getTime(); // not + 24 hours: some days have 23 or 25
};

/** The same day at a whole hour. */
export const atHour = (ms: number, hour: number) => new Date(dayStart(ms)).setHours(hour);

export const isoDay = (ms: number) => {
  const d = new Date(ms);
  return [d.getFullYear(), d.getMonth() + 1, d.getDate()].map((n) => String(n).padStart(2, '0')).join('-');
};

/** "5:00 PM" or "17:00", as is usual in the phone's language. */
export const timeLabel = (ms: number) => new Date(ms).toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' });

/** "Wed 16 Dec" */
export const dayLabel = (ms: number) => {
  const d = new Date(ms);
  return `${d.toLocaleDateString(undefined, { weekday: 'short' })} ${d.getDate()} ${d.toLocaleDateString(undefined, { month: 'short' })}`;
};

export const greeting = (ms: number) => {
  const hour = new Date(ms).getHours();
  return hour >= 5 && hour < 12 ? 'Good morning' : hour >= 12 && hour < 17 ? 'Good afternoon' : 'Good evening';
};
