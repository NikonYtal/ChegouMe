# ChegouMe

App Android gratuita para moverse en bus por Vigo: cuánto le falta al bus, por dónde pasa y cómo llegar.

> Aplicación independiente. **No es oficial ni está vinculada a Vitrasa ni al Concello de Vigo.**

<p align="center">
  <a href="docs/presentacion.png"><img src="docs/presentacion.png" width="73%" alt="Capturas de ChegouMe"></a>
  <a href="https://github.com/NikonYtal/ChegouMe/raw/main/docs/video.webp"><img src="docs/video.webp" width="25.6%" alt="Vídeo de ChegouMe"></a>
</p>

## Qué hace

- **Tiempos de llegada** de cada parada, y el horario guardado cuando no hay conexión.
- **Mapa** con las paradas y el recorrido de cada línea.
- **Cómo llegar** de un punto a otro, a pie y en bus, con transbordos.
- **Favoritos** con sus próximos buses.
- **Lector de QR** para abrir una parada desde el código de la marquesina.
- **Avisos** de calles cortadas, obras e incidencias de tráfico.
- **Tres diseños** a elegir en Ajustes: Clásico, Billete y Ría.
- Modo claro, modo oscuro y ahorro de batería.

## Descargar

Baja el archivo `.apk` de la [última versión](https://github.com/NikonYtal/ChegouMe/releases/latest) y ábrelo en el móvil. Android te pedirá permiso para instalar aplicaciones desde el navegador.

Necesitas Android 7.0 o posterior y un móvil de 64 bits (ARM), como casi todos los actuales.

## Compilar

Necesitas Android Studio, o el SDK de Android y un JDK. Funciona desde Android 7.0 (API 24).

```
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Está hecha con Kotlin, Jetpack Compose y MapLibre Native. No hace falta ninguna clave de API.

La carpeta `tools/` tiene los scripts de Python que generan los datos incluidos en la app (mapa, calles, recorridos y horarios). El horario programado se renueva cada semana en la rama `horarios`, y la app lo descarga sola.

## Licencias

El **código** está bajo licencia [MIT](LICENSE). Los datos y recursos incluidos **no** son MIT y conservan su propia licencia:

| Recurso | Origen | Licencia |
| --- | --- | --- |
| Paradas, recorridos, horario programado y cortes de tráfico | [Concello de Vigo](https://datos.vigo.org) | ODC-BY |
| Tiempos de llegada y avisos de líneas | Vitrasa | De su titular |
| Accidentes y carreteras | [DGT](https://nap.dgt.es) | Condiciones de la DGT |
| Mapa y calles | © OpenStreetMap contributors, [OpenFreeMap](https://openfreemap.org), © OpenMapTiles | ODbL y las de cada proyecto |
| Fotos de calles (`calle_*.webp`), recortadas y difuminadas | EAPI y lolailo / Mapillary | CC BY-SA 4.0 |
| Iconos | [Phosphor](https://phosphoricons.com) | MIT |
| Lector de códigos QR | [ZXing](https://github.com/zxing/zxing) | Apache 2.0 |
| Letra Kanit | [Kanit](https://github.com/cadsondemak/kanit) | OFL 1.1 |
| Letra Plus Jakarta Sans | [Plus Jakarta Sans](https://github.com/tokotype/PlusJakartaSans) | OFL 1.1 |
