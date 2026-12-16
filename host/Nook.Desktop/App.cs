using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.ApplicationLifetimes;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Themes.Fluent;
using Avalonia.Threading;
using Nook.Core;
using Tmds.DBus.Protocol;

namespace Nook.Desktop;

internal sealed class App : Application
{
    private readonly CancellationTokenSource _stop = new();
    private Task _lifetime = Task.CompletedTask;

    [STAThread]
    public static async Task<int> Main(string[] args)
    {
        var builder = AppBuilder.Configure<App>()
            .UsePlatformDetect()
            .With(new MacOSPlatformOptions { ShowInDock = false });

        try
        {
            return builder.StartWithClassicDesktopLifetime(args, ShutdownMode.OnExplicitShutdown);
        }
        finally
        {
            // The dispatcher no longer runs here. Finish network and USB cleanup off the UI thread.
            if (builder.Instance is App app)
            {
                app._stop.Cancel();
                await app._lifetime.ConfigureAwait(false);
                app._stop.Dispose();
            }
        }
    }

    public override void Initialize()
    {
        Name = "Nook";
        Styles.Add(new FluentTheme());
    }

    public override void OnFrameworkInitializationCompleted()
    {
        base.OnFrameworkInitializationCompleted();
        if (ApplicationLifetime is not IClassicDesktopStyleApplicationLifetime desktop)
            throw new InvalidOperationException("Nook 桌面端需要桌面应用生命周期。");
        var tray = new TrayIcon
        {
            Icon = OperatingSystem.IsMacOS() ? MenuBarIcon() : LoadIcon("Nook.png"),
            ToolTipText = "Nook",
            Menu = new NativeMenu { new NativeMenuItem("Nook 正在启动") { IsEnabled = false } },
            IsVisible = true
        };
        MacOSProperties.SetIsTemplateIcon(tray, true);
        TrayIcon.SetIcons(this, [tray]);
        _lifetime = Task.Run(() => RunAsync(desktop, tray));
    }

    private async Task RunAsync(IClassicDesktopStyleApplicationLifetime desktop, TrayIcon tray)
    {
        try
        {
            await using var agent = new Agent();
            await agent.StartAsync(_stop.Token);
            var settings = new DesktopSettings();
            var hasWatcher = !OperatingSystem.IsLinux() || await HasTrayWatcherAsync();
            Dispatcher.UIThread.Post(() =>
            {
                var menu = new AgentMenu(agent, tray, desktop, settings);
                menu.Start(hasWatcher && tray.NativeMenuExporter != null);
            });
            await agent.WaitForShutdownAsync(_stop.Token);
        }
        catch (OperationCanceledException) when (_stop.IsCancellationRequested) { }
        catch (Exception error) when (!_stop.IsCancellationRequested)
        {
            Dispatcher.UIThread.Post(() =>
            {
                tray.IsVisible = false;
                var failure = new Window
                {
                    Title = "Nook 无法启动",
                    Width = 400,
                    SizeToContent = SizeToContent.Height,
                    WindowStartupLocation = WindowStartupLocation.CenterScreen,
                    Content = new TextBlock
                    {
                        Text = error.Message,
                        TextWrapping = Avalonia.Media.TextWrapping.Wrap,
                        Margin = new Thickness(24)
                    }
                };
                failure.Closed += (_, _) => desktop.Shutdown(1);
                failure.Show();
            });
        }
    }

    // A running session bus alone does not imply that the desktop displays tray icons.
    private static async Task<bool> HasTrayWatcherAsync()
    {
        if (DBusAddress.Session is not { } address) return false;
        try
        {
            using var connection = new DBusConnection(address);
            await connection.ConnectAsync();
            using var watcher = await connection.WatchNameOwnerAsync("org.kde.StatusNotifierWatcher");
            return watcher.GetCurrentOwner() != null;
        }
        catch (Exception error) when (error is DBusConnectionException or DBusErrorReplyException)
        {
            Console.Error.WriteLine($"无法查询系统托盘，切换到控制窗口。{error.Message}");
            return false;
        }
    }

    private static WindowIcon MenuBarIcon()
    {
        // Avalonia.Native sizes this menu item to 17 pt. Align the template to Retina pixels.
        using var icon = new RenderTargetBitmap(new PixelSize(38, 34));
        using (var canvas = icon.CreateDrawingContext())
        {
            var ink = Brushes.Black;
            canvas.DrawRectangle(null, new Pen(ink, 3), new Rect(2.5, 3.5, 33, 21), 4, 4);
            canvas.FillRectangle(ink, new Rect(10, 15, 4, 5), 1);
            canvas.FillRectangle(ink, new Rect(17, 8, 4, 12), 1);
            canvas.FillRectangle(ink, new Rect(24, 11, 4, 9), 1);
            canvas.FillRectangle(ink, new Rect(17, 25, 4, 5));
            canvas.FillRectangle(ink, new Rect(11, 29, 16, 3), 1.5f);
        }
        return new WindowIcon(icon);
    }

    internal static WindowIcon LoadIcon(string file)
    {
        using var icon = typeof(App).Assembly.GetManifestResourceStream($"Nook.Desktop.Assets.{file}")
            ?? throw new InvalidOperationException($"缺少图标 {file}");
        return new WindowIcon(icon);
    }
}
