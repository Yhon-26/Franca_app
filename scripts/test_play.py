"""No red, archivos privados ni credenciales reales."""
import unittest
from tempfile import TemporaryDirectory
from pathlib import Path
from zipfile import ZipFile
from verificar_play import PACKAGE, check_identity, compare_payload
from privacidad_play import revisar_logs


class PublicationTest(unittest.TestCase):
    valid = "Franca · Versión de prueba\nResponsable: Equipo de pruebas\nContacto: test@franca.demo\nWeb: https://franca.demo/privacidad"

    def test_format(self):
        check_identity(self.valid, PACKAGE)

    def test_logs(self):
        with TemporaryDirectory() as folder:
            path = Path(folder)
            (path / "Screen.kt").write_text('Log.i("demo", amount)', "utf-8")
            with self.assertRaises(SystemExit):
                revisar_logs(path)

    def test_payload(self):
        with TemporaryDirectory() as folder:
            plain, signed = (Path(folder) / name for name in ("plain", "signed"))
            with ZipFile(plain, "w") as z:
                z.writestr("base/dex/classes.dex", b"demo")
            with self.assertRaises(SystemExit):
                compare_payload(plain, plain)
            for data in (b"demo", b"modified"):
                with ZipFile(signed, "w") as z:
                    z.writestr("META-INF/TEST.RSA", b"fixture")
                    z.writestr("base/dex/classes.dex", data)
                if data == b"demo":
                    compare_payload(plain, signed)
                else:
                    with self.assertRaises(SystemExit):
                        compare_payload(plain, signed)

    def test_package(self):
        for value in (None, "", PACKAGE + ".personal"):
            with self.assertRaises(SystemExit):
                check_identity(self.valid, value)

    def test_draft(self):
        for value in ("Pendiente", "Borrador", "Por definir", ""):
            with self.assertRaises(SystemExit):
                check_identity(self.valid.replace("Equipo de pruebas", value), PACKAGE)

    def test_links(self):
        for value in ("http://franca.demo", "https://example.com", "https://localhost",
                      "https://a@b.demo", "https://franca.demo/#", "https://127.0.0.1", ""):
            with self.subTest(value=value), self.assertRaises(SystemExit):
                check_identity(self.valid.replace("https://franca.demo/privacidad", value), PACKAGE)

    def test_email(self):
        for value in ("test", "help@example.org", "a@b.demo?cc=test", "a@b.demo\nContacto: b@a.demo"):
            with self.assertRaises(SystemExit):
                check_identity(self.valid.replace("test@franca.demo", value), PACKAGE)
