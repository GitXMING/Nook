using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Nook.Core;

namespace Nook.Desktop;

internal sealed class SharingWindow : Window
{
    private readonly Agent _agent;
    private readonly UsageSharing _initial;
    private readonly CheckBox _total = new() { Content = "今日总用量（全部服务商）" };
    private readonly CheckBox _providers = new() { Content = "服务商分项用量" };
    private readonly Dictionary<string, CheckBox> _accounts = [];
    private readonly StackPanel _rows = new();
    private readonly TextBlock _lookup = new() { Text = "正在读取订阅账号…", TextWrapping = TextWrapping.Wrap };
    private readonly TextBlock _error = new() { IsVisible = false, TextWrapping = TextWrapping.Wrap };
    private readonly Button _save = new();

    public SharingWindow(Agent agent)
    {
        _agent = agent;
        _initial = agent.Status.Sharing;
        Title = "Magpie 共享";
        Width = 420;
        CanResize = false;
        SizeToContent = SizeToContent.Height;
        WindowStartupLocation = WindowStartupLocation.CenterScreen;

        _total.IsChecked = _initial.Total;
        _providers.IsChecked = _initial.Providers;
        _total.IsCheckedChanged += (_, _) => UpdateAction();
        _providers.IsCheckedChanged += (_, _) => UpdateAction();
        // Existing permissions can be removed even when Magpie is unavailable.
        foreach (var id in _initial.Accounts) AddAccount(id, true);
        UpdateAction();
        var cancel = new Button { Content = "取消", IsCancel = true };
        cancel.Click += (_, _) => Close();
        _save.Click += async (_, _) => await SaveAsync();
        Content = new StackPanel
        {
            Margin = new Thickness(24), Spacing = 14,
            Children =
            {
                new TextBlock { Text = "共享给本机所有已配对的屏幕", FontWeight = FontWeight.SemiBold },
                new StackPanel { Children = { _total, _providers } },
                new TextBlock { Text = "订阅额度", FontWeight = FontWeight.SemiBold },
                new ScrollViewer
                {
                    MaxHeight = 240,
                    Content = new StackPanel { Children = { _lookup, _rows } }
                },
                _error,
                new StackPanel
                {
                    Orientation = Orientation.Horizontal, Spacing = 10,
                    HorizontalAlignment = HorizontalAlignment.Right, Children = { cancel, _save }
                }
            }
        };
        Opened += async (_, _) => await LoadAccountsAsync();
    }

    private CheckBox AddAccount(string id, bool selected)
    {
        var account = new CheckBox { Content = id, IsChecked = selected };
        account.IsCheckedChanged += (_, _) => UpdateAction();
        _accounts.Add(id, account);
        _rows.Children.Add(account);
        return account;
    }

    private async Task LoadAccountsAsync()
    {
        try
        {
            var options = await _agent.ListAccountsAsync();
            if (!IsVisible) return;
            foreach (var option in options)
            {
                if (!_accounts.TryGetValue(option.Id, out var account)) account = AddAccount(option.Id, false);
                account.Content = new TextBlock
                {
                    Text = $"{option.Provider} · {option.Id}", TextWrapping = TextWrapping.Wrap
                };
            }
            _lookup.IsVisible = options.Length == 0;
            _lookup.Text = "当前没有可用的订阅账号";
        }
        catch (Exception error)
        {
            if (IsVisible) _lookup.Text = $"无法读取订阅账号 · {error.Message}";
        }
    }

    private UsageSharing Selected() => new(_total.IsChecked == true, _providers.IsChecked == true,
        _accounts.Where(pair => pair.Value.IsChecked == true).Select(pair => pair.Key).ToArray());

    private void UpdateAction() =>
        _save.Content = _initial.Enabled && !Selected().Enabled ? "关闭共享" : "保存";

    private async Task SaveAsync()
    {
        IsEnabled = false;
        _error.IsVisible = false;
        try
        {
            var sharing = Selected();
            await Task.Run(() => _agent.SetSharingAsync(sharing, _initial));
            if (IsVisible) Close();
        }
        catch (Exception error)
        {
            if (!IsVisible) return;
            _error.Text = error.Message;
            _error.IsVisible = true;
            IsEnabled = true;
        }
    }
}
