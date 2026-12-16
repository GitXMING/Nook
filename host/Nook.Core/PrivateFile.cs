namespace Nook.Core;

public static class PrivateFile
{
    public static string DirectoryPath
    {
        get
        {
            string root = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData,
                Environment.SpecialFolderOption.Create);
            if (string.IsNullOrEmpty(root)) throw new IOException("找不到本机应用数据目录");
            return Path.Combine(root, "Nook");
        }
    }

    public static void Write(string file, byte[] contents, bool overwrite)
    {
        var options = new FileStreamOptions { Mode = FileMode.CreateNew, Access = FileAccess.Write };
        if (!OperatingSystem.IsWindows())
            options.UnixCreateMode = UnixFileMode.UserRead | UnixFileMode.UserWrite;

        string temporary = file + "." + Path.GetRandomFileName();
        try
        {
            using (var stream = new FileStream(temporary, options))
                stream.Write(contents);
            File.Move(temporary, file, overwrite);
        }
        finally
        {
            File.Delete(temporary);
        }
    }
}
