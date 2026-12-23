package dev.erid.slice;

import io.avaje.webview.Webview;
import java.util.concurrent.TimeUnit;

/** Con ERID_SELF_TEST: pulsa los botones reales, imprime lo que se ve y cierra la ventana. */
final class SelfTest {

  private static volatile boolean passed;

  private SelfTest() {}

  static boolean passed() {
    return passed;
  }

  private static final String SCRIPT = """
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

        const odd = 'ñandú 世界 "comillas" \\\\ </script>';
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

        check('origen sin servidor', !location.protocol.startsWith('http'), location.href);
        return results.join('\\n');
      })()
      """;

  static void install(Webview view) {
    view.onPageLoaded(_ -> view.evalResult(SCRIPT)
        .orTimeout(20, TimeUnit.SECONDS)
        .whenComplete((result, error) -> {
          var report = error != null ? "FALLO " + error : Json.stringArray(result).getFirst();
          passed = error == null && !report.contains("FALLO");
          System.out.println(report);
          view.dispatch(view::close);
        }));
  }
}
