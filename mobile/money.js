// Keep exact decimal strings at both ends of the API.
function decimal(input, allowZero = false) {
  const text = input.trim();
  if (!/^\d{1,17}(\.\d{1,2})?$/.test(text)) return null;
  const [whole, part = ''] = text.split('.');
  const result = whole.replace(/^0+(?=\d)/, '') + '.' + part.padEnd(2, '0');
  return allowZero || result !== '0.00' ? result : null;
}

function rupees(value) {
  const [whole, fraction] = value.split('.');
  const prefix = whole.slice(0, -3).replace(/\B(?=(\d{2})+(?!\d))/g, ',');
  return '₹' + (prefix ? prefix + ',' : '') + whole.slice(-3) + '.' + fraction;
}

function transaction(form, accounts, requestId) {
  const amount = decimal(form.value);
  const description = form.name.trim();
  if (!description || !amount) throw new Error('Enter a name and a positive amount with up to two decimal places.');
  const data = {type:form.type, amount, description, clientRequestId:requestId};
  if (form.type !== 'INCOME') {
    const from = accounts.find(a => a.id === form.from);
    if (!from) throw new Error('Select a source account.');
    if (amount.length > from.balance.length || (amount.length === from.balance.length && amount > from.balance))
      throw new Error('This account has insufficient funds. Choose another account or a smaller amount.');
    data.sourceAccountId = from.id;
  }
  if (form.type !== 'EXPENSE') {
    if (!accounts.some(a => a.id === form.to)) throw new Error('Select a destination account.');
    if (data.sourceAccountId === form.to) throw new Error('Choose two different accounts.');
    data.destinationAccountId = form.to;
  }
  return data;
}

module.exports = {decimal, rupees, transaction};
