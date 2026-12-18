from pathlib import Path
import os
import glob
import zipfile
import plistlib
import subprocess
import tempfile
from icloud_profile_services import profile_allows_cloud_documents, signed_claims_cloud_documents

files = glob.glob(os.environ['RUNNER_TEMP'] + '/native-export/*.ipa')
if len(files) != 1:
    raise SystemExit('No se generó una sola IPA')

group = 'group.com.tifloacosta.app'
with zipfile.ZipFile(files[0]) as z:
    app_info_path = next((p for p in z.namelist()
                          if p.startswith('Payload/') and p.endswith('.app/Info.plist')), None)
    extension_info_path = next((p for p in z.namelist()
                                if '.appex/Info.plist' in p), None)
    if not app_info_path or not extension_info_path:
        raise SystemExit('Falta la app o su Share Extension')
    app_info = plistlib.loads(z.read(app_info_path))
    expected_languages = {'es', 'en', 'pt', 'fr', 'it', 'de'}
    declared_languages = set(app_info.get('CFBundleLocalizations', []))
    if declared_languages != expected_languages:
        raise SystemExit('Idiomas declarados incorrectos en IPA: ' + str(sorted(declared_languages)))
    for language in expected_languages - {'es'}:
        resource = next((p for p in z.namelist()
                         if p.startswith('Payload/') and
                         p.endswith('.app/' + language + '.lproj/Localizable.strings')), None)
        if not resource:
            raise SystemExit('Falta el catálogo de idioma ' + language + ' dentro de la IPA')
    print('Seis idiomas de TifloAcosta declarados y empaquetados correctamente')
    if os.environ.get('TIFLO_NEURAL_SIGNING_DIAGNOSTIC') == '1':
        if os.environ.get('TIFLO_SIGNING_PREFLIGHT') != '1':
            raise SystemExit('Diagnóstico neuronal no distribuible')
        import json
        root = app_info_path.rsplit('/Info.plist', 1)[0]
        notices = sorted((Path(os.environ['RUNNER_TEMP']) / 'neural' / 'notices').glob('*.txt'))
        if len(notices) != 21:
            raise SystemExit('Inventario de licencias neuronales incompleto')
        for notice in notices:
            if z.read(root + '/' + notice.name) != notice.read_bytes():
                raise SystemExit('Aviso neuronal distinto del verificado: ' + notice.name)
        catalog = json.loads(z.read(root + '/reader-neural-voice-catalog.json'))
        if len(catalog['voices']) != 102 or sum(bool(x.get('preview')) for x in catalog['voices']) != 40:
            raise SystemExit('Catálogo neuronal incompleto')
        print('Diagnóstico neuronal: 102 entradas, 40 muestras y 21 avisos verificados. No distribución.')
    if os.environ.get('TIFLO_IOS_MARKETING_VERSION') in {'1.7', '1.7.1', '1.7.2', '1.7.3', '1.8'}:
        # ShazamKit is an App ID service, not a signed entitlement.
        # The owner verified activation in Apple Developer (issue 352).
        # Verify the actual packaged Drive configuration without logging its value.
        expected_drive = os.environ.get('TIFLO_CINEMA_PUBLIC_DRIVE_API_KEY', '').strip()
        actual_drive = str(app_info.get('TifloCinemaPublicDriveAPIKey', '')).strip()
        if not expected_drive or actual_drive != expected_drive:
            raise SystemExit('Falta o no coincide la configuración del catálogo público de Google Drive en la IPA')
        print('Configuración del catálogo público de Google Drive verificada sin revelar valores')
    ext_info = plistlib.loads(z.read(extension_info_path))
    if os.environ.get('TIFLO_IOS_MARKETING_VERSION') in {'1.7', '1.7.1', '1.7.2', '1.7.3', '1.8'}:
        if set(ext_info.get('CFBundleLocalizations', [])) != expected_languages:
            raise SystemExit('Idiomas declarados incorrectos en extensión Compartir')
        extension_root = extension_info_path.rsplit('/Info.plist', 1)[0]
        for language in expected_languages:
            if extension_root + '/' + language + '.lproj/Localizable.strings' not in z.namelist():
                raise SystemExit('Falta idioma de Compartir: ' + language)
        print('Extensión Compartir: seis idiomas empaquetados')
    for info, identifier in [(app_info, 'com.tifloacosta.app'),
                             (ext_info, 'com.tifloacosta.app.ShareExtension')]:
        if info.get('CFBundleIdentifier') != identifier:
            raise SystemExit('Identificador incorrecto: ' + str(info.get('CFBundleIdentifier')))
        actual_version = str(info.get('CFBundleVersion'))
        if actual_version != os.environ['IOS_BUILD_VERSION']:
            raise SystemExit('Número de compilación distinto en ' + identifier +
                             ': ' + actual_version + ' frente a ' + os.environ['IOS_BUILD_VERSION'])
        expected_version = os.environ.get('TIFLO_IOS_MARKETING_VERSION', '1.2')
        if info.get('CFBundleShortVersionString') != expected_version:
            raise SystemExit('Versión pública incorrecta: se esperaba ' + expected_version + ', se obtuvo ' + str(info.get('CFBundleShortVersionString')))
    if ext_info.get('NSExtension', {}).get('NSExtensionPointIdentifier') != 'com.apple.share-services':
        raise SystemExit('Extensión Compartir sin punto de entrada')

    with tempfile.TemporaryDirectory(prefix='tiflo-ipa-') as temp:
        z.extractall(temp)
        for info_path, identifier in [
            (app_info_path, 'com.tifloacosta.app'),
            (extension_info_path, 'com.tifloacosta.app.ShareExtension')
        ]:
            bundle = Path(temp) / info_path.rsplit('/Info.plist', 1)[0]
            embedded = bundle / 'embedded.mobileprovision'
            if not embedded.exists():
                raise SystemExit('No está el perfil de firma de ' + identifier)
            decoded = subprocess.check_output(
                ['security', 'cms', '-D', '-i', str(embedded)]
            )
            profile = plistlib.loads(decoded)
            profile_groups = profile.get('Entitlements', {}).get(
                'com.apple.security.application-groups', [])
            if group not in profile_groups:
                raise SystemExit('El perfil de ' + identifier +
                                 ' carece del App Group ' + group)
            try:
                signed = subprocess.check_output(
                    ['codesign', '-d', '--entitlements', '-', '--xml', str(bundle)],
                    stderr=subprocess.DEVNULL
                )
                entitlements = plistlib.loads(signed)
            except Exception as error:
                raise SystemExit('No se pueden inspeccionar los permisos firmados de ' +
                                 identifier + ': ' + str(error))
            if profile.get('Entitlements', {}).get('application-identifier') != '3A8G8A62YZ.' + identifier or entitlements.get('application-identifier') != '3A8G8A62YZ.' + identifier:
                raise SystemExit('Identificador firmado o de perfil incorrecto: ' + identifier)
            subprocess.check_call(['codesign', '--verify', '--strict', str(bundle)])
            signed_groups = entitlements.get('com.apple.security.application-groups', [])
            if group not in signed_groups:
                raise SystemExit('La firma de ' + identifier +
                                 ' no incluye ' + group)
            if identifier == 'com.tifloacosta.app':
                for source in (profile.get('Entitlements', {}), entitlements):
                    for key in ('com.apple.developer.icloud-container-identifiers',
                                'com.apple.developer.ubiquity-container-identifiers'):
                        if 'iCloud.com.tifloacosta.app' not in source.get(key, []):
                            raise SystemExit('Falta permiso iCloud del perfil o firma: ' + key)
                # Un perfil es una lista de autorización; la firma debe declarar el servicio concreto.
                if not profile_allows_cloud_documents(profile.get('Entitlements', {}).get('com.apple.developer.icloud-services')):
                    raise SystemExit('Falta autorización CloudDocuments en el perfil')
                if not signed_claims_cloud_documents(entitlements.get('com.apple.developer.icloud-services')):
                    raise SystemExit('Falta declaración explícita CloudDocuments en la firma')
                print('Contenedor privado iCloud autorizado y firmado')
            print('App Group autorizado y firmado para ' + identifier)

print('IPA verificada: app y extensión firmadas con el mismo App Group')
