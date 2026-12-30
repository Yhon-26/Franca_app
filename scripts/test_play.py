"""No red, archivos privados ni credenciales reales."""
import unittest
from verificar_play import PACKAGE, check_identity


class PublicationTest(unittest.TestCase):
    valid = "Franca · Versión de prueba\nResponsable: Equipo de pruebas\nContacto: test@franca.demo\nWeb: https://franca.demo/privacidad"

    def test_format(self):
        check_identity(self.valid, PACKAGE)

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
