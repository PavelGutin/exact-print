# Exact Print

An Android print service that prints photos at an exact physical size, straight from the **Print**
command in Google Photos and other apps. Set the width *or* the height; the photo keeps its shape
and is never cropped.

**Status: early.** Tested with two Samsung phones and one Brother printer.

## Use it

1. Install `exact-print.apk` from [Releases](../../releases).
2. Open Exact Print, tap **Print settings**, and turn the service on.
3. In Google Photos, open a photo and choose **Print**.
4. Choose the printer whose description starts with **Exact Print**. The same printer may also be
   listed by Android's own print service.
5. Expand the print options and tap **More options** to set the size. It is remembered for next time.

## Good to know

- The preview in Android's print dialog still shows the app's own page, which may look cropped.
  Android gives print services no way to change it. The printed page follows the size you chose.
- A size that does not fit the paper is refused, with the largest size that does fit.
- Android 14 and newer give print services only a cropped, low-resolution copy of HDR photos. For
  those, Exact Print compares that copy with the photos on the phone and prints the original. This
  needs photo access and happens entirely on the phone. If no photo clearly matches, for example
  because it is only in the cloud, nothing is printed.
- Documents with more than a single photo are printed normally.
- The printer must support IPP and accept PDF.
- No accounts, cloud services, ads, or tracking. Photos go only to your printer, over the local
  network, using unencrypted IPP.

## Libraries

[JIPP](https://github.com/HPInc/jipp) (MIT) and
[PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) (Apache 2.0).

Licensed under Apache 2.0.
