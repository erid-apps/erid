await (async () => {
  const wait = ms => new Promise(r => setTimeout(r, ms));
  const text = id => document.getElementById(id)?.textContent ?? '';
  const click = id => document.getElementById(id).click();
  const until = async (test, what) => {
    for (let i = 0; i < 200; i++) { if (test()) return; await wait(25); }
    throw new Error('sin respuesta: ' + what);
  };
  await until(() => document.getElementById('greet'), 'React');
  const results = [];
  const check = (name, ok, seen) => results.push((ok ? 'OK    ' : 'FALLO ') + name + ' -> ' + seen);

  click('greet');
  await until(() => text('greet-out'), 'greet');
  check('promesa resuelta', text('greet-out').startsWith('Hola, Erid'), text('greet-out'));

  const odd = 'ñandú 世界 "comillas" \\ </script>';
  const echoed = await window.erid.invoke('greet', odd);
  check('caracteres especiales', echoed.includes(odd), echoed);

  click('divide');
  await until(() => text('divide-out'), 'divide');
  check('error de Java', text('divide-out').includes('dividir entre cero'), text('divide-out'));

  const unknown = await window.erid.invoke('borrarTodo').then(() => 'resuelta', e => e.message);
  check('comando no registrado', unknown.includes('no registrado'), unknown);

  click('slow');
  const before = Number(text('ticks'));
  await until(() => text('slow-out') === 'terminado', 'slow');
  const ticks = Number(text('ticks')) - before;
  check('interfaz viva durante 1 s de Java', ticks >= 5, ticks + ' ticks');

  check('origen propio', /^(erid|tauri):\/\/localhost$/.test(location.origin), location.href + ', seguro=' + isSecureContext);

  click('lazy');
  await until(() => text('lazy-out'), 'import dinámico');
  const entry = document.querySelector('script[type=module][src]')?.src ?? '';
  check('módulos separados', entry.endsWith('.js') && text('lazy-out') === 'módulo cargado aparte', entry.split('/').pop() + ' + ' + text('lazy-out'));

  const data = await fetch('data.json').then(r => r.json(), e => ({ name: 'error ' + e.message }));
  check('fetch de un asset', data.name === 'Erid', data.name);

  // Tauri responde index.html a lo que no existe; el 404 solo se exige al esquema propio.
  if (location.protocol === 'erid:') {
    const missing = await Promise.all(['nope.json', '%2e%2e%2fselftest.js', 'assets'].map(
      path => fetch(path).then(r => r.status, e => e.message)));
    check('fuera de web/ no se sirve', missing.every(s => s === 404), missing.join(', '));
  }

  const runs = Number(localStorage.getItem('erid-runs') ?? 0) + 1;
  localStorage.setItem('erid-runs', String(runs));
  check('localStorage', localStorage.getItem('erid-runs') === String(runs), 'arranque n.º ' + runs);
  return results.join('\n');
})()
