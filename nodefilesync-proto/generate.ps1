cd schema
echo "cleanup"
Remove-Item gen -Recurse -Force
echo "generating buf"
buf generate -o .
echo "done"
cd ..