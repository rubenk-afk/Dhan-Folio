// Use integer minor units for the five two-decimal currencies in this lesson.
function parseAmount(text) {
  if (!/^\d{1,9}(\.\d{1,2})?$/.test(text.trim())) return null;
  const [units, fraction = ''] = text.trim().split('.');
  return Number(units) * 100 + Number(fraction.padEnd(2, '0')) || null;
}

function summarize(entries, currency) {
  const totals = {bank: currency === 'INR' ? 500000 : 0, cash: 0, income: 0, spent: 0};
  for (const row of entries) {
    if (row.currency !== currency || row.removed) continue;
    if (row.kind === 'INCOME') {
      totals.bank += row.amount;
      totals.income += row.amount;
    } else if (row.kind === 'EXPENSE') {
      totals.bank -= row.amount;
      totals.spent += row.amount;
    } else if (row.kind === 'TRANSFER') {
      totals.bank -= row.amount;
      totals.cash += row.amount;
    }
  }
  return totals;
}

function merge(...batches) {
  const entries = new Map();
  for (const row of batches.flat()) {
    const old = entries.get(row.id);
    if (!old || row.edited > old.edited ||
        (row.edited === old.edited && row.revision > old.revision)) {
      entries.set(row.id, row);
    }
  }
  return [...entries.values()].sort((a,b) => b.created - a.created || b.id.localeCompare(a.id));
}

module.exports = {parseAmount, summarize, merge};
