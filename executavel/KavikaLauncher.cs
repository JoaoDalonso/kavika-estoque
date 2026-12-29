using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;

namespace KavikaEstoque
{
    internal static class Launcher
    {
        private delegate bool ConsoleCtrlDelegate(int ctrlType);

        [DllImport("kernel32.dll")]
        private static extern bool SetConsoleCtrlHandler(ConsoleCtrlDelegate handlerRoutine, bool add);

        private static ConsoleCtrlDelegate _ctrlHandler;

        private static int Main(string[] args)
        {
            Console.Title = "Kavika Estoque";
            try
            {
                Console.OutputEncoding = Encoding.UTF8;
            }
            catch
            {
                // Ignora se o terminal nao suportar UTF-8.
            }

            string baseDir = AppDomain.CurrentDomain.BaseDirectory.TrimEnd(Path.DirectorySeparatorChar);
            string jar = LocalizarJar(baseDir);
            if (jar == null)
            {
                Erro("Arquivo 'kavika-estoque.jar' nao encontrado em '" + baseDir + "' nem em 'target\\kavika-estoque.jar'.\n" +
                     "Execute 'mvnw.cmd clean package' antes de iniciar.");
                return 1;
            }

            string java = LocalizarJava();
            if (java == null)
            {
                Erro("Java 21 nao encontrado neste computador.\n" +
                     "Instale o Java 21 (JDK ou JRE) ou use a versao portatil em 'dist\\KavikaEstoque\\KavikaEstoque.exe'.");
                return 1;
            }

            Console.WriteLine("Iniciando Kavika Estoque...");
            Console.WriteLine("Feche esta janela (ou pressione Ctrl+C) para encerrar com seguranca.");
            Console.WriteLine();

            string quotedArgs = "-jar \"" + jar + "\"" + (args.Length > 0 ? " " + string.Join(" ", args.Select(Aspas)) : "");
            var psi = new ProcessStartInfo
            {
                FileName = java,
                Arguments = quotedArgs,
                WorkingDirectory = baseDir,
                UseShellExecute = false
            };

            using (var proc = Process.Start(psi))
            {
                if (proc == null)
                {
                    Erro("Nao foi possivel iniciar o processo Java.");
                    return 1;
                }

                Console.CancelKeyPress += (sender, e) =>
                {
                    e.Cancel = true;
                };

                _ctrlHandler = ctrlType =>
                {
                    try
                    {
                        if (!proc.HasExited)
                        {
                            proc.WaitForExit(4500);
                        }
                    }
                    catch { }
                    return false;
                };
                SetConsoleCtrlHandler(_ctrlHandler, true);

                proc.WaitForExit();
                if (proc.ExitCode != 0)
                {
                    Console.WriteLine();
                    Console.WriteLine("O sistema encerrou com codigo " + proc.ExitCode + ". Verifique o log acima.");
                    Pausar();
                }
                return proc.ExitCode;
            }
        }

        private static string LocalizarJar(string baseDir)
        {
            string direto = Path.Combine(baseDir, "kavika-estoque.jar");
            if (File.Exists(direto)) return direto;
            string target = Path.Combine(baseDir, "target", "kavika-estoque.jar");
            return File.Exists(target) ? target : null;
        }

        private static string LocalizarJava()
        {
            string javaHome = Environment.GetEnvironmentVariable("JAVA_HOME");
            if (!string.IsNullOrWhiteSpace(javaHome))
            {
                string candidato = Path.Combine(javaHome.Trim(), "bin", "java.exe");
                if (File.Exists(candidato)) return candidato;
            }

            string pathEnv = Environment.GetEnvironmentVariable("PATH") ?? "";
            foreach (string dir in pathEnv.Split(Path.PathSeparator))
            {
                if (string.IsNullOrWhiteSpace(dir)) continue;
                try
                {
                    string candidato = Path.Combine(dir.Trim(), "java.exe");
                    if (File.Exists(candidato)) return candidato;
                }
                catch
                {
                    // Ignora entradas invalidas no PATH.
                }
            }

            string[] raizes =
            {
                @"C:\Program Files\Java",
                @"C:\Program Files\Eclipse Adoptium",
                @"C:\Program Files\Microsoft"
            };
            foreach (string raiz in raizes)
            {
                if (!Directory.Exists(raiz)) continue;
                foreach (string pasta in Directory.GetDirectories(raiz).OrderByDescending(x => x))
                {
                    string candidato = Path.Combine(pasta, "bin", "java.exe");
                    if (File.Exists(candidato)) return candidato;
                }
            }

            return null;
        }

        private static string Aspas(string arg)
        {
            return arg.Contains(" ") ? "\"" + arg.Replace("\"", "\\\"") + "\"" : arg;
        }

        private static void Erro(string msg)
        {
            Console.ForegroundColor = ConsoleColor.Red;
            Console.WriteLine("[ERRO] " + msg);
            Console.ResetColor();
            Pausar();
        }

        private static void Pausar()
        {
            Console.WriteLine();
            Console.Write("Pressione qualquer tecla para fechar...");
            try { Console.ReadKey(true); } catch { }
        }
    }
}
