# Ayuda de PULSAR

PULSAR es un cliente Android para transmitir juegos y escritorio desde un PC con
[Apollo](https://github.com/ClassicOldSong/Apollo) (también funciona con
[Sunshine](https://github.com/LizardByte/Sunshine)).

## Configuración inicial

1. Instala Apollo en el PC (Windows) y ábrelo una vez para crear el usuario de su
   panel web.
2. Conecta el teléfono y el PC a la misma red. Para la menor latencia, usa Wi-Fi de
   5 GHz o 6 GHz en el teléfono y cable Ethernet en el PC.
3. Abre PULSAR. El PC debería aparecer solo (descubrimiento mDNS). Si no aparece,
   pulsa **Añadir PC manualmente** y escribe su dirección IP.
4. Toca el PC. PULSAR mostrará un PIN de 4 dígitos.
5. En el PC, abre el panel web de Apollo (`https://localhost:47990`), ve a la
   pestaña **PIN** e introduce ese PIN.
6. Una vez emparejado, elige una aplicación (por ejemplo **Desktop**) para empezar.

## Solución de problemas

**El PC no aparece o sale como desconectado**

- Comprueba que Apollo se está ejecutando en el PC.
- Comprueba que ambos dispositivos están en la misma red y que el router no aísla
  los clientes Wi-Fi ("aislamiento AP").
- Revisa el firewall del PC. Apollo usa estos puertos por defecto:
  - TCP: 47984, 47989, 47990 (panel web), 48010
  - UDP: 47998, 47999, 48000, 48002, 48010
- Mantén pulsado el PC en PULSAR y usa **Probar conexión de red** para ver si
  algún puerto está bloqueado.

**Imagen entrecortada, cortes o latencia alta**

- Baja la tasa de bits o la resolución en **Ajustes**.
- Prueba otro códec de vídeo (H.264, HEVC o AV1): no todos los decodificadores del
  teléfono rinden igual.
- Evita los repetidores Wi-Fi y las redes de 2,4 GHz.
- Activa las estadísticas de rendimiento en pantalla para ver dónde está el
  problema (red, decodificación o renderizado).

**La conexión falla al iniciar la transmisión**

- Actualiza Apollo a la última versión.
- Reinicia Apollo y vuelve a intentarlo. Si el error se repite, empareja de nuevo
  el PC.

## Teclas personalizadas

En **Ajustes → Configuración avanzada → Importar teclas personalizadas** puedes cargar un archivo
JSON con combinaciones de teclas propias. Aparecen en el menú de juego, dentro de
**Enviar teclas especiales**.

Formato:

```json
{
  "data": [
    { "name": "Copiar", "keys": ["VK_LCONTROL", "VK_C"] },
    { "name": "Administrador de tareas", "keys": ["VK_LCONTROL", "VK_LSHIFT", "VK_ESCAPE"] },
    { "name": "Captura (hex)", "keys": ["0x5B", "0x2C"] }
  ]
}
```

- `name`: texto que se muestra en el menú.
- `keys`: teclas que se pulsan juntas, en orden. Cada una es una constante `VK_`
  (las disponibles están en
  [`KeyMapper.java`](../app/src/main/java/com/limelight/utils/KeyMapper.java)) o un
  código de tecla virtual de Windows en hexadecimal (`0x..`).

Si el archivo no es válido, PULSAR muestra un aviso y no añade las teclas.
